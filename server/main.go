package main

import (
	"context"
	"crypto/sha256"
	"crypto/tls"
	"errors"
	"flag"
	"fmt"
	"log"
	"net"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"
)

var version = "dev"

func main() {
	if err := run(os.Args[1:]); err != nil {
		log.Fatal(err)
	}
}

func run(args []string) error {
	if len(args) == 1 && args[0] == "--version" {
		fmt.Println(version)
		return nil
	}
	if len(args) == 0 {
		return errors.New("usage: veylthread-server {init|pairing-code|serve|update} [options]")
	}
	flags := flag.NewFlagSet(args[0], flag.ContinueOnError)
	configPath := flags.String("config", "/etc/veylthread/server.json", "server configuration")
	var address, devicePath, statePath *string
	if args[0] == "serve" {
		address = flags.String("listen", ":47717", "TCP listen address")
		devicePath = flags.String("device", "/dev/uinput", "Linux uinput device")
		statePath = flags.String("state-dir", os.Getenv("STATE_DIRECTORY"), "pairing state directory (defaults to the configuration directory)")
	}
	if err := flags.Parse(args[1:]); err != nil {
		return err
	}
	if flags.NArg() != 0 {
		return errors.New("unexpected positional arguments")
	}
	switch args[0] {
	case "update":
		return updateServer()
	case "init":
		return createConfig(*configPath)
	case "pairing-code":
		cert, token, err := loadConfig(*configPath)
		if err != nil {
			return err
		}
		fmt.Println(pairingCode(cert, token))
		return nil
	case "serve":
		return serve(*configPath, *address, *devicePath, *statePath)
	default:
		return fmt.Errorf("unknown command %q", args[0])
	}
}

func serve(configPath, address, devicePath, statePath string) error {
	cert, token, err := loadConfig(configPath)
	if err != nil {
		return err
	}
	device, err := openInput(devicePath)
	if err != nil {
		return err
	}
	defer device.close()
	listener, err := tls.Listen("tcp", address, &tls.Config{
		MinVersion: tls.VersionTLS13, Certificates: []tls.Certificate{cert},
	})
	if err != nil {
		return err
	}
	defer listener.Close()
	fingerprint := sha256.Sum256(cert.Certificate[0])
	state := statePath
	if state == "" {
		state = filepath.Dir(configPath)
	}
	dir := filepath.Join(state, fmt.Sprintf("pairings-%x", fingerprint))
	if err := os.MkdirAll(dir, 0700); err != nil {
		return fmt.Errorf("open pairing state: %w", err)
	}
	unpublish, err := advertise(listener.Addr().(*net.TCPAddr), fingerprint)
	if err != nil {
		return fmt.Errorf("advertise Veylthread through Avahi: %w", err)
	}
	defer unpublish()
	ctx, cancel := signal.NotifyContext(context.Background(), syscall.SIGTERM, os.Interrupt)
	defer cancel()
	go func() {
		<-ctx.Done()
		listener.Close()
	}()
	log.Printf("listening on %s", listener.Addr())
	server := &sessionServer{device: device, token: token,
		pairs: &pairings{fingerprint: fingerprint, dir: dir, now: time.Now, notify: notifyPairing},
	}
	slots := make(chan struct{}, 16)
	for {
		conn, err := listener.Accept()
		if err != nil {
			if ctx.Err() != nil {
				return nil
			}
			return err
		}
		select {
		case slots <- struct{}{}:
			go func(conn net.Conn) {
				defer func() { <-slots }()
				server.handle(conn)
			}(conn)
		default:
			conn.Close()
		}
	}
}
