package main

import (
	"bytes"
	"crypto/sha256"
	"crypto/tls"
	"encoding/base64"
	"encoding/json"
	"errors"
	"net"
	"path/filepath"
	"reflect"
	"sync"
	"testing"
	"time"
)

type memoryInput struct {
	mu     sync.Mutex
	events []event
}

func (d *memoryInput) emit(events ...event) error {
	d.mu.Lock()
	defer d.mu.Unlock()
	d.events = append(d.events, events...)
	return nil
}

func TestSessionAuthenticationAndRelease(t *testing.T) {
	device := &memoryInput{}
	token := bytes.Repeat([]byte{9}, 24)
	server := &sessionServer{device: device, token: token}
	connect := func(secret []byte, reply message) (*json.Encoder, *json.Decoder, func()) {
		client, peer := net.Pipe()
		done := make(chan struct{})
		go func() {
			defer close(done)
			server.handle(peer)
		}()
		closeClient := func() {
			client.Close()
			<-done
		}
		t.Cleanup(closeClient)
		encoder, decoder := json.NewEncoder(client), json.NewDecoder(client)
		hello := message{Type: "hello", Version: 1, Token: base64.RawURLEncoding.EncodeToString(secret)}
		if err := encoder.Encode(hello); err != nil {
			t.Fatal(err)
		}
		expectMessage(t, decoder, reply)
		return encoder, decoder, closeClient
	}

	_, _, denied := connect([]byte("wrong"), message{Type: "error", Reason: "auth"})
	denied()
	write, read, closeFirst := connect(token, message{Type: "ready", Version: 1, Chords: true})
	if err := write.Encode(message{Type: "button", Button: "left", Action: "down"}); err != nil {
		t.Fatal(err)
	}
	if err := write.Encode(message{Type: "chord", Keys: []string{"a", "b"}}); err != nil {
		t.Fatal(err)
	}
	if err := write.Encode(message{Type: "ping"}); err != nil {
		t.Fatal(err)
	}
	expectMessage(t, read, message{Type: "pong"})
	_, _, busy := connect(token, message{Type: "error", Reason: "busy"})
	busy()
	closeFirst()
	expected := []event{
		{evKey, leftButton, 1}, syncEvent,
		{evKey, 30, 1}, {evKey, 48, 1}, syncEvent, {evKey, 48, 0}, {evKey, 30, 0}, syncEvent,
		{evKey, leftButton, 0}, syncEvent,
	}
	if !reflect.DeepEqual(device.events, expected) {
		t.Fatalf("want %v, got %v", expected, device.events)
	}
	_, _, reconnect := connect(token, message{Type: "ready", Version: 1, Chords: true})
	reconnect()
}

func expectMessage(t *testing.T, decoder *json.Decoder, expected message) {
	t.Helper()
	var actual message
	if err := decoder.Decode(&actual); err != nil || !reflect.DeepEqual(actual, expected) {
		t.Fatalf("want %+v, got %+v (%v)", expected, actual, err)
	}
}

func TestConfigKeepsIdentity(t *testing.T) {
	path := filepath.Join(t.TempDir(), "server.json")
	if err := createConfig(path); err != nil {
		t.Fatal(err)
	}
	cert, token, err := loadConfig(path)
	if err != nil {
		t.Fatal(err)
	}
	code := pairingCode(cert, token)
	if len(code) != 75 {
		t.Fatalf("invalid pairing code length: %d", len(code))
	}
	if createConfig(path) == nil {
		t.Fatal("init must preserve existing identity")
	}
	cert, token, err = loadConfig(path)
	if err != nil || pairingCode(cert, token) != code {
		t.Fatal("pairing code changed")
	}
}

func TestInputMapping(t *testing.T) {
	session := inputSession{held: make(map[uint16]bool)}
	actual, ok := session.events(message{Type: "text", Text: "Ź"})
	expected := keyEvents(letterCodes['x'-'a'], []uint16{keyAltGr, keyShift})
	if !ok || !reflect.DeepEqual(actual, expected) {
		t.Fatalf("invalid mapping for ź: %v", actual)
	}
	if actual, ok = session.events(message{Type: "text", Text: "a🙂"}); ok || len(actual) > 0 {
		t.Fatalf("invalid text must not produce partial output: %v", actual)
	}
	if _, ok := session.events(message{Type: "move", X: 128}); ok {
		t.Fatal("accepted out-of-range motion")
	}
}

func TestScrollInput(t *testing.T) {
	session := inputSession{}
	for _, steps := range []int{1, -1, 10, -10} {
		actual, ok := session.events(message{Type: "scroll", Y: steps})
		expected := []event{{evRel, relWheel, int32(steps)}, syncEvent}
		if !ok || !reflect.DeepEqual(actual, expected) {
			t.Errorf("scroll %d: want %v, got %v", steps, expected, actual)
		}
	}
	for _, steps := range []int{11, -11} {
		actual, ok := session.events(message{Type: "scroll", Y: steps})
		if ok || len(actual) != 0 {
			t.Errorf("out-of-range scroll %d produced %v", steps, actual)
		}
	}
}

func TestPinnedTLSSession(t *testing.T) {
	path := filepath.Join(t.TempDir(), "server.json")
	if err := createConfig(path); err != nil {
		t.Fatal(err)
	}
	cert, token, err := loadConfig(path)
	if err != nil {
		t.Fatal(err)
	}
	server := &sessionServer{device: &memoryInput{}, token: token}
	pin := sha256.Sum256(cert.Certificate[0])
	connect := func(expected [32]byte) *tls.Conn {
		raw, peer := net.Pipe()
		done := make(chan struct{})
		go func() {
			defer close(done)
			server.handle(tls.Server(peer, &tls.Config{
				MinVersion: tls.VersionTLS13, Certificates: []tls.Certificate{cert},
			}))
		}()
		t.Cleanup(func() {
			raw.Close()
			peer.Close()
			<-done
		})
		raw.SetDeadline(time.Now().Add(2 * time.Second))
		return tls.Client(raw, &tls.Config{
			MinVersion: tls.VersionTLS13, InsecureSkipVerify: true,
			VerifyConnection: func(state tls.ConnectionState) error {
				if sha256.Sum256(state.PeerCertificates[0].Raw) != expected {
					return errors.New("certificate pin mismatch")
				}
				return nil
			},
		})
	}
	wrong := connect([32]byte{})
	if err := wrong.Handshake(); err == nil {
		t.Fatal("a mismatched pin must fail the TLS handshake")
	}

	client := connect(pin)
	hello := message{Type: "hello", Version: 1, Token: base64.RawURLEncoding.EncodeToString(token)}
	if err := json.NewEncoder(client).Encode(hello); err != nil {
		t.Fatal(err)
	}
	expectMessage(t, json.NewDecoder(client), message{Type: "ready", Version: 1, Chords: true})
}

func TestChordInput(t *testing.T) {
	session := inputSession{}
	actual, ok := session.events(message{Type: "chord", Keys: []string{"a", "ctrl", "f12"}})
	expected := []event{
		{evKey, keyCtrl, 1}, {evKey, 30, 1}, {evKey, 88, 1}, syncEvent,
		{evKey, 88, 0}, {evKey, 30, 0}, {evKey, keyCtrl, 0}, syncEvent,
	}
	if !ok || !reflect.DeepEqual(actual, expected) {
		t.Fatalf("want %v, got %v", expected, actual)
	}

	for _, keys := range [][]string{nil, {"a", "a"}, {"ctrl", "a", "unknown"}} {
		actual, ok := session.events(message{Type: "chord", Keys: keys})
		if ok || len(actual) != 0 {
			t.Errorf("invalid chord %v produced %v", keys, actual)
		}
	}
}
