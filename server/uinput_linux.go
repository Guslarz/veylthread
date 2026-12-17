package main

import (
	"bytes"
	"encoding/binary"
	"fmt"
	"os"
	"syscall"
	"unsafe"
)

const (
	uiDevCreate  = 0x5501
	uiDevDestroy = 0x5502
	uiDevSetup   = 0x405c5503
	uiSetEvBit   = 0x40045564
	uiSetKeyBit  = 0x40045565
	uiSetRelBit  = 0x40045566
)

type uinput struct {
	file *os.File
}

type uinputSetup struct {
	Bus     uint16
	Vendor  uint16
	Product uint16
	Version uint16
	Name    [80]byte
	Effects uint32
}

func ioctl(file *os.File, request, arg uintptr) error {
	_, _, errno := syscall.Syscall(syscall.SYS_IOCTL, file.Fd(), request, arg)
	if errno != 0 {
		return fmt.Errorf("uinput ioctl %#x: %w", request, errno)
	}
	return nil
}

func openInput(path string) (*uinput, error) {
	file, err := os.OpenFile(path, os.O_WRONLY, 0)
	if err != nil {
		return nil, err
	}
	if err := setupInput(file); err != nil {
		file.Close()
		return nil, err
	}
	return &uinput{file: file}, nil
}

func setupInput(file *os.File) error {
	for _, kind := range []uintptr{evKey, evRel} {
		if err := ioctl(file, uiSetEvBit, kind); err != nil {
			return err
		}
	}
	// The ISO keyboard block includes the letters, punctuation and modifiers.
	for code := uintptr(1); code <= 57; code++ {
		if err := ioctl(file, uiSetKeyBit, code); err != nil {
			return err
		}
	}
	for _, code := range []uintptr{103, 105, 106, 108, 111, leftButton, rightButton} {
		if err := ioctl(file, uiSetKeyBit, code); err != nil {
			return err
		}
	}
	for _, codes := range []map[string]uint16{chordCodes, chordModifiers} {
		for _, code := range codes {
			if code > 57 {
				if err := ioctl(file, uiSetKeyBit, uintptr(code)); err != nil {
					return err
				}
			}
		}
	}
	for _, axis := range []uintptr{relX, relY, relWheel} {
		if err := ioctl(file, uiSetRelBit, axis); err != nil {
			return err
		}
	}
	setup := uinputSetup{Bus: 0x06, Vendor: 1, Product: 1, Version: 1}
	copy(setup.Name[:], "Veylthread Keyboard and Mouse")
	_, _, errno := syscall.Syscall(syscall.SYS_IOCTL, file.Fd(), uiDevSetup, uintptr(unsafe.Pointer(&setup)))
	if errno != 0 {
		return fmt.Errorf("uinput setup: %w", errno)
	}
	return ioctl(file, uiDevCreate, 0)
}

func (d *uinput) emit(events ...event) error {
	var data bytes.Buffer
	// An input_event starts with two kernel-native long fields for its timestamp.
	// uinput ignores the timestamp. Native word size differs between ARMv7 and ARM64.
	var timestamp [2 * unsafe.Sizeof(uintptr(0))]byte
	for _, e := range events {
		data.Write(timestamp[:])
		data.Write(binary.NativeEndian.AppendUint16(nil, e.kind))
		data.Write(binary.NativeEndian.AppendUint16(nil, e.code))
		data.Write(binary.NativeEndian.AppendUint32(nil, uint32(e.value)))
	}
	_, err := d.file.Write(data.Bytes())
	return err
}

func (d *uinput) close() {
	_ = ioctl(d.file, uiDevDestroy, 0)
	_ = d.file.Close()
}
