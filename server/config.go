package main

import (
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"fmt"
	"math/big"
	"os"
	"path/filepath"
	"time"
)

type config struct {
	CertPEM []byte
	KeyPEM  []byte
	Token   []byte
}

func createConfig(path string) error {
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return err
	}
	serial, err := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 128))
	if err != nil {
		return err
	}
	now := time.Now()
	template := &x509.Certificate{
		SerialNumber: serial, NotBefore: now.Add(-time.Hour), NotAfter: now.AddDate(10, 0, 0),
		KeyUsage: x509.KeyUsageDigitalSignature, ExtKeyUsage: []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
	}
	cert, err := x509.CreateCertificate(rand.Reader, template, template, &key.PublicKey, key)
	if err != nil {
		return err
	}
	privateKey, err := x509.MarshalPKCS8PrivateKey(key)
	if err != nil {
		return err
	}
	token := make([]byte, 24)
	if _, err := rand.Read(token); err != nil {
		return err
	}
	cfg := config{
		CertPEM: pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: cert}),
		KeyPEM:  pem.EncodeToMemory(&pem.Block{Type: "PRIVATE KEY", Bytes: privateKey}),
		Token:   token,
	}
	draft, err := os.CreateTemp(filepath.Dir(path), ".veylthread-*")
	if err != nil {
		return err
	}
	defer os.Remove(draft.Name())
	writeErr := json.NewEncoder(draft).Encode(cfg)
	closeErr := draft.Close()
	if writeErr != nil {
		return writeErr
	}
	if closeErr != nil {
		return closeErr
	}
	return os.Link(draft.Name(), path)
}

func loadConfig(path string) (tls.Certificate, []byte, error) {
	var cfg config
	data, err := os.ReadFile(path)
	if err != nil {
		return tls.Certificate{}, nil, err
	}
	if err := json.Unmarshal(data, &cfg); err != nil {
		return tls.Certificate{}, nil, fmt.Errorf("invalid configuration: %w", err)
	}
	if len(cfg.Token) != 24 {
		return tls.Certificate{}, nil, fmt.Errorf("invalid pairing secret")
	}
	cert, err := tls.X509KeyPair(cfg.CertPEM, cfg.KeyPEM)
	return cert, cfg.Token, err
}

func pairingCode(cert tls.Certificate, token []byte) string {
	fingerprint := sha256.Sum256(cert.Certificate[0])
	return base64.RawURLEncoding.EncodeToString(append(fingerprint[:], token...))
}
