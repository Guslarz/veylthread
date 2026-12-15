package main

import (
	"bytes"
	"crypto/sha256"
	"crypto/sha512"
	"crypto/tls"
	"encoding/hex"
	"encoding/json"
	"errors"
	"net"
	"path/filepath"
	"reflect"
	"regexp"
	"sync"
	"testing"
	"time"

	"filippo.io/edwards25519"
)

func TestSPAKE2Vector(t *testing.T) {
	// Generated independently using libsodium. Android verifies the same transcript.
	client, _ := hex.DecodeString("37f953170da6432a605f84ed81c33d555a766ce9ff1468b750394f1b7ddbd602")
	scalar := [32]byte{2}
	secret, _ := new(edwards25519.Scalar).SetCanonicalBytes(scalar[:])
	pin := bytes.Repeat([]byte{0x42}, 32)
	server, proofA, proofB := spakeServerExchange("012345", client, pin, secret)
	expected := [3]string{
		"26909a91f00f68ae07d60c2fec66c4845db634b3146a00182696bc2ec882570b",
		"268c1ec598371aa650e543dd7117909275e52c68092a2a74e58509f39bff321c",
		"40e4ae90a967ea8efc9df5945f8c63df7b082fba2e5c2505c674a22f6d509c23",
	}
	if got := [3]string{hex.EncodeToString(server), hex.EncodeToString(proofA), hex.EncodeToString(proofB)}; got != expected {
		t.Fatalf("want %v, got %v", expected, got)
	}
	pin[0]++
	_, otherProofA, otherProofB := spakeServerExchange("012345", client, pin, secret)
	if bytes.Equal(otherProofA, proofA) || bytes.Equal(otherProofB, proofB) {
		t.Fatal("both confirmations must bind the TLS certificate")
	}
}

func TestCodeExpiryAndAttemptLimit(t *testing.T) {
	now := time.Now()
	var notices []string
	p := &pairings{
		dir: t.TempDir(), now: func() time.Time { return now },
		notify: func(code string) error {
			notices = append(notices, code)
			return nil
		},
	}
	for range 2 {
		if reason := p.probe(); reason != "" {
			t.Fatal(reason)
		}
	}
	if len(notices) != 1 || !regexp.MustCompile("^[0-9]{6}$").MatchString(notices[0]) {
		t.Fatalf("expected one notification with six digits, got %v", notices)
	}
	var pending *pairingCodeState
	for range 5 {
		var reason string
		pending, reason = p.start()
		if reason != "" {
			t.Fatal(reason)
		}
	}
	if _, reason := p.start(); reason != "pair_attempts" {
		t.Fatal(reason)
	}
	now = now.Add(time.Minute)
	if reason := p.finish(pending, make([]byte, tokenSize)); reason != "pair_expired" {
		t.Fatal(reason)
	}
	if reason := p.probe(); reason != "" || len(notices) != 2 || notices[1] == notices[0] {
		t.Fatalf("expired code was not replaced: %s (%v)", reason, notices)
	}
}

func TestPairingTLSAndReconnect(t *testing.T) {
	config := filepath.Join(t.TempDir(), "server.json")
	if err := createConfig(config); err != nil {
		t.Fatal(err)
	}
	cert, _, err := loadConfig(config)
	if err != nil {
		t.Fatal(err)
	}
	pin := sha256.Sum256(cert.Certificate[0])
	var code string
	dir := t.TempDir()
	p := &pairings{fingerprint: pin, dir: dir, now: time.Now, notify: func(value string) error {
		code = value
		return nil
	}}
	connect := func(state *pairings) (*json.Encoder, *json.Decoder, func()) {
		t.Helper()
		raw, peer := net.Pipe()
		done := make(chan struct{})
		go func() {
			defer close(done)
			conn := tls.Server(localTestConn{peer}, &tls.Config{
				MinVersion: tls.VersionTLS13, Certificates: []tls.Certificate{cert},
			})
			(&sessionServer{device: &memoryInput{}, pairs: state}).handle(conn)
		}()
		raw.SetDeadline(time.Now().Add(2 * time.Second))
		client := tls.Client(raw, &tls.Config{
			MinVersion: tls.VersionTLS13, InsecureSkipVerify: true,
			VerifyConnection: func(state tls.ConnectionState) error {
				if sha256.Sum256(state.PeerCertificates[0].Raw) != pin {
					return errors.New("certificate pin mismatch")
				}
				return nil
			},
		})
		closeBoth := func() {
			raw.Close()
			<-done
		}
		t.Cleanup(closeBoth)
		return json.NewEncoder(client), json.NewDecoder(client), closeBoth
	}
	send := func(encoder *json.Encoder, msg message) {
		t.Helper()
		if err := encoder.Encode(msg); err != nil {
			t.Fatal(err)
		}
	}
	write, read, closeProbe := connect(p)
	send(write, message{Type: "pair_probe", Version: 1})
	expectMessage(t, read, message{Type: "pair_pending", Version: 1})
	closeProbe()
	secret, _ := new(edwards25519.Scalar).SetCanonicalBytes(append([]byte{1}, make([]byte, 31)...))
	digest := sha512.Sum512([]byte(code))
	w, _ := new(edwards25519.Scalar).SetUniformBytes(digest[:])
	clientPoint := new(edwards25519.Point).ScalarMult(w, spakeM)
	clientPoint.Add(clientPoint, edwards25519.NewGeneratorPoint())
	start := func(encoder *json.Encoder, decoder *json.Decoder, token string) message {
		t.Helper()
		send(encoder, message{Type: "pair", Version: 1, Point: wireEncoding.EncodeToString(clientPoint.Bytes())})
		var challenge message
		if err := decoder.Decode(&challenge); err != nil || challenge.Type != "pair_challenge" {
			t.Fatalf("unexpected challenge: %+v (%v)", challenge, err)
		}
		return message{Type: "pair_confirm", Version: 1, Token: token,
			Proof: wireEncoding.EncodeToString(testClientProof(t, challenge, clientPoint, secret, w, pin))}
	}

	badWrite, badRead, closeBad := connect(p)
	bad := start(badWrite, badRead, wireEncoding.EncodeToString(bytes.Repeat([]byte{3}, tokenSize)))
	bad.Proof = "invalid"
	send(badWrite, bad)
	expectMessage(t, badRead, message{Type: "error", Reason: "auth"})
	closeBad()

	tokenA := wireEncoding.EncodeToString(bytes.Repeat([]byte{1}, tokenSize))
	tokenB := wireEncoding.EncodeToString(bytes.Repeat([]byte{2}, tokenSize))
	writeA, readA, closeA := connect(p)
	proofA := start(writeA, readA, tokenA)
	writeB, readB, closeB := connect(p)
	proofB := start(writeB, readB, tokenB)
	send(writeA, proofA)
	send(writeB, proofB)
	var replies [2]message
	var wg sync.WaitGroup
	wg.Go(func() { _ = readA.Decode(&replies[0]) })
	wg.Go(func() { _ = readB.Decode(&replies[1]) })
	wg.Wait()
	closeA()
	closeB()
	if replies[1].Type == "paired" {
		replies[0], replies[1] = replies[1], replies[0]
		tokenA, tokenB = tokenB, tokenA
	}
	want := [2]message{{Type: "paired", Version: 1}, {Type: "error", Reason: "pair_expired"}}
	if !reflect.DeepEqual(replies, want) {
		t.Fatalf("want one successful pairing, got %+v", replies)
	}
	restarted := &pairings{dir: dir}
	write, read, closeRejected := connect(restarted)
	send(write, message{Type: "hello", Version: 1, Token: tokenB})
	expectMessage(t, read, message{Type: "error", Reason: "auth"})
	closeRejected()
	write, read, _ = connect(restarted)
	send(write, message{Type: "hello", Version: 1, Token: tokenA})
	expectMessage(t, read, message{Type: "ready", Version: 1, Chords: true})
}

type localTestConn struct{ net.Conn }

func (localTestConn) RemoteAddr() net.Addr { return &net.TCPAddr{IP: net.IPv4(127, 0, 0, 1)} }

func testClientProof(t *testing.T, challenge message, clientPoint *edwards25519.Point, secret, w *edwards25519.Scalar, pin [32]byte) []byte {
	t.Helper()
	point, err := wireEncoding.DecodeString(challenge.Point)
	if err != nil {
		t.Fatal(err)
	}
	peer, err := new(edwards25519.Point).SetBytes(point)
	if err != nil {
		t.Fatal(err)
	}
	mask := new(edwards25519.Point).ScalarMult(w, spakeN)
	peer.Subtract(peer, mask)
	peer.MultByCofactor(peer)
	shared := new(edwards25519.Point).ScalarMult(secret, peer)
	proofA, proofB := spakeProofs(clientPoint.Bytes(), point, shared.Bytes(), w, pin[:])
	if wireEncoding.EncodeToString(proofB) != challenge.Proof {
		t.Fatal("server proof mismatch")
	}
	return proofA
}
