package main

import (
	"context"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"fmt"
	"log"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/godbus/dbus/v5"
)

const (
	codeLifetime       = time.Minute
	maxPairingAttempts = 5
	tokenSize          = 24
)

var wireEncoding = base64.RawURLEncoding

type pairingCodeState struct {
	code     string
	expires  time.Time
	attempts int
	used     bool
}

type pairings struct {
	mu          sync.Mutex
	pending     *pairingCodeState
	fingerprint [32]byte
	dir         string
	now         func() time.Time
	notify      func(string) error
}

func (p *pairings) probe() string {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.pending != nil && !p.pending.used && p.now().Before(p.pending.expires) {
		if p.pending.attempts >= maxPairingAttempts {
			return "pair_attempts"
		}
		return ""
	}
	limit := int64(1_000_000)
	previous := int64(-1)
	if p.pending != nil {
		fmt.Sscanf(p.pending.code, "%d", &previous)
		limit--
	}
	value, err := rand.Int(rand.Reader, big.NewInt(limit))
	if err != nil {
		log.Printf("generate pairing code: %v", err)
		return "pairing"
	}
	number := value.Int64()
	if previous >= 0 && number >= previous {
		number++
	}
	code := fmt.Sprintf("%06d", number)
	expires := p.now().Add(codeLifetime)
	if err := p.notify(code); err != nil {
		log.Printf("display pairing notification: %v", err)
		return "notification"
	}
	p.pending = &pairingCodeState{code: code, expires: expires}
	return ""
}

func (p *pairings) start() (*pairingCodeState, string) {
	p.mu.Lock()
	defer p.mu.Unlock()
	code := p.pending
	if code == nil || code.used || !p.now().Before(code.expires) {
		return nil, "pair_expired"
	}
	if code.attempts >= maxPairingAttempts {
		return nil, "pair_attempts"
	}
	code.attempts++
	return code, ""
}

func (p *pairings) finish(code *pairingCodeState, token []byte) string {
	p.mu.Lock()
	defer p.mu.Unlock()
	if code != p.pending || code.used || !p.now().Before(code.expires) {
		return "pair_expired"
	}
	path := p.tokenPath(token)
	file, err := os.OpenFile(path, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0600)
	if err == nil {
		if err = file.Close(); err != nil {
			_ = os.Remove(path)
		}
	}
	if err != nil {
		log.Printf("save pairing token: %v", unwrapPathError(err))
		return "pairing"
	}
	code.used = true
	return ""
}

// The path includes a hash of the token and is unnecessary for diagnostics.
func unwrapPathError(err error) error {
	if pathError, ok := err.(*os.PathError); ok {
		return pathError.Err
	}
	return err
}

func (p *pairings) tokenPath(token []byte) string {
	hash := sha256.Sum256(token)
	return filepath.Join(p.dir, hex.EncodeToString(hash[:]))
}

func (p *pairings) accepts(token []byte) bool {
	_, err := os.Stat(p.tokenPath(token))
	return err == nil
}

func (p *pairings) exchange(first message, read func() (message, error), reply func(message) error) string {
	code, reason := p.start()
	if reason != "" {
		return reason
	}
	peer, err := wireEncoding.DecodeString(first.Point)
	if err != nil {
		return "protocol"
	}
	point, clientProof, serverProof := spakeServer(code.code, peer, p.fingerprint[:])
	if point == nil {
		return "protocol"
	}
	if reply(message{Type: "pair_challenge", Version: 1, Point: wireEncoding.EncodeToString(point),
		Proof: wireEncoding.EncodeToString(serverProof)}) != nil {
		return "protocol"
	}
	confirm, err := read()
	if err != nil || confirm.Type != "pair_confirm" || confirm.Version != 1 {
		return "protocol"
	}
	proof, proofErr := wireEncoding.DecodeString(confirm.Proof)
	token, tokenErr := wireEncoding.DecodeString(confirm.Token)
	if proofErr != nil || !hmac.Equal(proof, clientProof) || tokenErr != nil || len(token) != tokenSize {
		return "auth"
	}
	return p.finish(code, token)
}

func localPeer(addr net.Addr) bool {
	peer, ok := addr.(*net.TCPAddr)
	if !ok {
		return false
	}
	if peer.IP.IsLoopback() {
		return true
	}
	subnets, err := net.InterfaceAddrs()
	if err != nil {
		return false
	}
	for _, addr := range subnets {
		if subnet, ok := addr.(*net.IPNet); ok && subnet.Contains(peer.IP) {
			return true
		}
	}
	return false
}

func notifyPairing(code string) error {
	address := os.Getenv("DBUS_SESSION_BUS_ADDRESS")
	if address == "" {
		address = fmt.Sprintf("unix:path=/run/user/%d/bus", os.Getuid())
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	bus, err := dbus.Connect(address, dbus.WithContext(ctx))
	if err != nil {
		return err
	}
	defer bus.Close()
	return bus.Object("org.freedesktop.Notifications", "/org/freedesktop/Notifications").
		CallWithContext(ctx, "org.freedesktop.Notifications.Notify", 0,
			"Veylthread", uint32(0), "dialog-password", "Veylthread pairing",
			"Enter "+code+" in Veylthread on your phone. The code expires in one minute.",
			[]string{}, map[string]dbus.Variant{"transient": dbus.MakeVariant(true)}, int32(codeLifetime.Milliseconds())).Err
}
