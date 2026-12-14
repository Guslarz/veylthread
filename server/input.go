package main

import (
	"strings"
	"unicode"
	"unicode/utf8"
)

const (
	evSync = 0
	evKey  = 1
	evRel  = 2

	relX     = 0
	relY     = 1
	relWheel = 8

	leftButton  = 272
	rightButton = 273

	keyCtrl  = 29
	keyShift = 42
	keyAlt   = 56
	keyAltGr = 100
)

var keyCodes = map[string]uint16{
	"escape": 1, "tab": 15, "enter": 28, "backspace": 14, "space": 57,
	"left": 105, "right": 106, "up": 103, "down": 108, "delete": 111,
}

var modifiers = map[string]uint16{"ctrl": keyCtrl, "alt": keyAlt, "shift": keyShift}

var letterCodes = [26]uint16{
	30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50,
	49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44,
}

type symbol struct {
	code uint16
	mod  uint16
}

var plainSymbols = map[rune]uint16{
	' ': 57, '\n': 28, '\t': 15, '-': 12, '=': 13, '[': 26, ']': 27,
	';': 39, '\'': 40, '`': 41, '\\': 43, ',': 51, '.': 52, '/': 53,
}

var shiftedSymbols = map[rune]rune{
	'!': '1', '@': '2', '#': '3', '$': '4', '%': '5', '^': '6', '&': '7',
	'*': '8', '(': '9', ')': '0', '_': '-', '+': '=', '{': '[', '}': ']',
	':': ';', '"': '\'', '~': '`', '|': '\\', '<': ',', '>': '.', '?': '/',
}

var polishLetters = map[rune]rune{
	'ą': 'a', 'ć': 'c', 'ę': 'e', 'ł': 'l', 'ń': 'n', 'ó': 'o', 'ś': 's', 'ź': 'x', 'ż': 'z',
}

func symbolFor(r rune) (symbol, bool) {
	switch {
	case r >= 'a' && r <= 'z':
		return symbol{code: letterCodes[r-'a']}, true
	case r >= 'A' && r <= 'Z':
		return symbol{code: letterCodes[r-'A'], mod: keyShift}, true
	case r >= '1' && r <= '9':
		return symbol{code: uint16(r-'1') + 2}, true
	case r == '0':
		return symbol{code: 11}, true
	}
	if base, ok := polishLetters[unicode.ToLower(r)]; ok {
		return symbol{code: letterCodes[base-'a'], mod: keyAltGr}, true
	}
	if base, ok := shiftedSymbols[r]; ok {
		value, _ := symbolFor(base)
		value.mod = keyShift
		return value, true
	}
	code, ok := plainSymbols[r]
	return symbol{code: code}, ok
}

var syncEvent = event{kind: evSync}

func keyEvents(code uint16, mods []uint16) []event {
	events := make([]event, 0, len(mods)*2+4)
	for _, mod := range mods {
		events = append(events, event{evKey, mod, 1})
	}
	events = append(events, event{evKey, code, 1}, syncEvent, event{evKey, code, 0})
	for i := len(mods) - 1; i >= 0; i-- {
		events = append(events, event{evKey, mods[i], 0})
	}
	return append(events, syncEvent)
}

type inputSession struct {
	device eventDevice
	held   map[uint16]bool
}

func (s *inputSession) release() error {
	var events []event
	for code := range s.held {
		events = append(events, event{evKey, code, 0})
	}
	if len(events) == 0 {
		return nil
	}
	return s.device.emit(append(events, syncEvent)...)
}

func (s *inputSession) events(msg message) ([]event, bool) {
	switch msg.Type {
	case "move":
		if msg.X < -127 || msg.X > 127 || msg.Y < -127 || msg.Y > 127 {
			return nil, false
		}
		return []event{{evRel, relX, int32(msg.X)}, {evRel, relY, int32(msg.Y)}, syncEvent}, true
	case "scroll":
		if msg.Y < -10 || msg.Y > 10 {
			return nil, false
		}
		return []event{{evRel, relWheel, int32(msg.Y)}, syncEvent}, true
	case "button":
		var code uint16
		switch msg.Button {
		case "left":
			code = leftButton
		case "right":
			code = rightButton
		default:
			return nil, false
		}
		switch msg.Action {
		case "down":
			s.held[code] = true
			return []event{{evKey, code, 1}, syncEvent}, true
		case "up":
			delete(s.held, code)
			return []event{{evKey, code, 0}, syncEvent}, true
		case "tap":
			if s.held[code] {
				return nil, true
			}
			return keyEvents(code, nil), true
		}
	case "key":
		code, ok := keyCodes[msg.Key]
		if len(msg.Key) == 1 && msg.Key[0] >= 'a' && msg.Key[0] <= 'z' {
			code, ok = letterCodes[msg.Key[0]-'a'], true
		}
		if !ok || len(msg.Mods) > len(modifiers) {
			return nil, false
		}
		var mods []uint16
		seen := make(map[string]bool)
		for _, name := range msg.Mods {
			mod, ok := modifiers[name]
			if !ok || seen[name] {
				return nil, false
			}
			seen[name] = true
			mods = append(mods, mod)
		}
		return keyEvents(code, mods), true
	case "text":
		if msg.Text == "" || utf8.RuneCountInString(msg.Text) > 64 {
			return nil, false
		}
		var events []event
		for _, r := range msg.Text {
			value, ok := symbolFor(r)
			if !ok {
				return nil, false
			}
			var mods []uint16
			if value.mod != 0 {
				mods = append(mods, value.mod)
			}
			if value.mod == keyAltGr && strings.ContainsRune("ĄĆĘŁŃÓŚŹŻ", r) {
				mods = append(mods, keyShift)
			}
			events = append(events, keyEvents(value.code, mods)...)
		}
		return events, true
	}
	return nil, false
}
