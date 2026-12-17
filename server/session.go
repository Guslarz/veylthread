package main

import (
	"bufio"
	"crypto/subtle"
	"encoding/json"
	"log"
	"net"
	"sync"
	"time"
)

const sessionTimeout = 12 * time.Second

type message struct {
	Type    string   `json:"type"`
	Version int      `json:"version,omitempty"`
	Chords  bool     `json:"chords,omitempty"`
	Point   string   `json:"point,omitempty"`
	Proof   string   `json:"proof,omitempty"`
	Token   string   `json:"token,omitempty"`
	Reason  string   `json:"reason,omitempty"`
	X       int      `json:"x,omitempty"`
	Y       int      `json:"y,omitempty"`
	Button  string   `json:"button,omitempty"`
	Action  string   `json:"action,omitempty"`
	Key     string   `json:"key,omitempty"`
	Keys    []string `json:"keys,omitempty"`
	Mods    []string `json:"mods,omitempty"`
	Text    string   `json:"text,omitempty"`
}

type event struct {
	kind  uint16
	code  uint16
	value int32
}

type eventDevice interface {
	emit(...event) error
}

type sessionServer struct {
	device eventDevice
	token  []byte
	pairs  *pairings
	active sync.Mutex
}

func (s *sessionServer) handle(conn net.Conn) {
	defer conn.Close()
	reader := bufio.NewReaderSize(conn, 4096)
	writer := json.NewEncoder(conn)
	reply := func(msg message) error {
		if err := conn.SetWriteDeadline(time.Now().Add(3 * time.Second)); err != nil {
			return err
		}
		return writer.Encode(msg)
	}
	reject := func(reason string) { _ = reply(message{Type: "error", Reason: reason}) }
	read := func() (msg message, err error) {
		if err = conn.SetReadDeadline(time.Now().Add(sessionTimeout)); err != nil {
			return
		}
		line, err := reader.ReadSlice('\n')
		if err == nil {
			err = json.Unmarshal(line, &msg)
		}
		return msg, err
	}

	hello, err := read()
	if err != nil {
		return
	}
	if hello.Version == 1 && (hello.Type == "pair" || hello.Type == "pair_probe") {
		if s.pairs == nil || !localPeer(conn.RemoteAddr()) {
			reject("auth")
			return
		}
		if hello.Type == "pair_probe" {
			if reason := s.pairs.probe(); reason != "" {
				reject(reason)
				return
			}
			_ = reply(message{Type: "pair_pending", Version: 1})
			return
		}
		if reason := s.pairs.exchange(hello, read, reply); reason != "" {
			reject(reason)
			return
		}
		if reply(message{Type: "paired", Version: 1}) != nil {
			return
		}
		hello, err = read()
		if err != nil {
			return
		}
	}
	if hello.Type != "hello" || hello.Version != 1 {
		reject("protocol")
		return
	}
	token, err := wireEncoding.DecodeString(hello.Token)
	if err != nil || len(token) != tokenSize ||
		(subtle.ConstantTimeCompare(token, s.token) != 1 && (s.pairs == nil || !s.pairs.accepts(token))) {
		reject("auth")
		return
	}
	if !s.active.TryLock() {
		reject("busy")
		return
	}
	defer s.active.Unlock()
	input := inputSession{device: s.device, held: make(map[uint16]bool)}
	defer func() {
		if err := input.release(); err != nil {
			log.Printf("release input: %v", err)
		}
	}()
	if reply(message{Type: "ready", Version: 1, Chords: true}) != nil {
		return
	}
	for {
		msg, err := read()
		if err != nil {
			return
		}
		if msg.Type == "ping" {
			if reply(message{Type: "pong"}) != nil {
				return
			}
			continue
		}
		events, ok := input.events(msg)
		if !ok {
			reject("protocol")
			return
		}
		if len(events) > 0 {
			if err := input.device.emit(events...); err != nil {
				// A partial write may have pressed keys before reporting the error.
				for _, e := range events {
					if e.kind == evKey {
						input.held[e.code] = true
					}
				}
				log.Printf("write input: %v", err)
				reject("input")
				return
			}
		}
	}
}
