package main

import (
	"bytes"
	"crypto/hkdf"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"crypto/sha512"
	"encoding/binary"
	"encoding/hex"

	"filippo.io/edwards25519"
)

// RFC 9382 section 6.
var (
	spakeM = spakePoint("d048032c6ea0b6d697ddc2e86bda85a33adac920f1bf18e1b0c6d166a5cecdaf")
	spakeN = spakePoint("d3bfb518f44f3430f29d0c92af503865a1ed3281dc69b35dd868ba85f886c4ab")
)

func spakePoint(encoded string) *edwards25519.Point {
	data, err := hex.DecodeString(encoded)
	if err != nil {
		panic(err)
	}
	point, err := new(edwards25519.Point).SetBytes(data)
	if err != nil {
		panic(err)
	}
	return point
}

func spakeServer(code string, clientPoint, fingerprint []byte) (point, clientProof, serverProof []byte) {
	random := make([]byte, 64)
	rand.Read(random)
	secret, _ := new(edwards25519.Scalar).SetUniformBytes(random)
	return spakeServerExchange(code, clientPoint, fingerprint, secret)
}

func spakeServerExchange(code string, clientPoint, fingerprint []byte, secret *edwards25519.Scalar) (point, clientProof, serverProof []byte) {
	peer, err := new(edwards25519.Point).SetBytes(clientPoint)
	if err != nil || !bytes.Equal(peer.Bytes(), clientPoint) {
		return nil, nil, nil
	}
	digest := sha512.Sum512([]byte(code))
	w, _ := new(edwards25519.Scalar).SetUniformBytes(digest[:])
	mask := new(edwards25519.Point).ScalarMult(w, spakeM)
	peer.Subtract(peer, mask)
	peer.MultByCofactor(peer)
	if peer.Equal(edwards25519.NewIdentityPoint()) == 1 {
		return nil, nil, nil
	}
	shared := new(edwards25519.Point).ScalarMult(secret, peer)
	public := new(edwards25519.Point).ScalarBaseMult(secret)
	mask.ScalarMult(w, spakeN)
	public.Add(public, mask)
	point = public.Bytes()
	clientProof, serverProof = spakeProofs(clientPoint, point, shared.Bytes(), w, fingerprint)
	return point, clientProof, serverProof
}

func spakeProofs(clientPoint, serverPoint, shared []byte, w *edwards25519.Scalar, fingerprint []byte) ([]byte, []byte) {
	wBytes := w.Bytes()
	for i, j := 0, len(wBytes)-1; i < j; i, j = i+1, j-1 {
		wBytes[i], wBytes[j] = wBytes[j], wBytes[i]
	}
	var transcript []byte
	for _, part := range [][]byte{[]byte("veylthread-client"), []byte("veylthread-server"), clientPoint, serverPoint, shared, wBytes} {
		transcript = binary.LittleEndian.AppendUint64(transcript, uint64(len(part)))
		transcript = append(transcript, part...)
	}
	hash := sha256.Sum256(transcript)
	keys, err := hkdf.Key(sha256.New, hash[16:], nil, "ConfirmationKeys"+string(fingerprint), 32)
	if err != nil {
		panic(err)
	}
	proof := func(key []byte) []byte {
		mac := hmac.New(sha256.New, key)
		mac.Write(transcript)
		return mac.Sum(nil)
	}
	return proof(keys[:16]), proof(keys[16:])
}
