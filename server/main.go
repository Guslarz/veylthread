package main

import (
	"crypto/tls"
	"errors"
	"flag"
	"fmt"
	"log"
	"net"
	"os"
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
		return errors.New("usage: veylthread-server {init|pairing-code|serve} [options]")
	}
	flags := flag.NewFlagSet(args[0], flag.ContinueOnError)
	configPath := flags.String("config", "/etc/veylthread/server.json", "server configuration")
	var address, devicePath *string
	if args[0] == "serve" {
		address = flags.String("listen", ":47717", "TCP listen address")
		devicePath = flags.String("device", "/dev/uinput", "Linux uinput device")
	}
	if err := flags.Parse(args[1:]); err != nil {
		return err
	}
	if flags.NArg() != 0 {
		return errors.New("unexpected positional arguments")
	}
	switch args[0] {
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
		return serve(*configPath, *address, *devicePath)
	default:
		return fmt.Errorf("unknown command %q", args[0])
	}
}

func serve(configPath, address, devicePath string) error {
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
	log.Printf("listening on %s", listener.Addr())
	server := &sessionServer{device: device, token: token}
	slots := make(chan struct{}, 16)
	for {
		conn, err := listener.Accept()
		if err != nil {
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
