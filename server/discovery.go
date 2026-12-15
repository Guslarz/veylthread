package main

import (
	"context"
	"fmt"
	"net"
	"os"
	"strings"
	"time"

	"github.com/godbus/dbus/v5"
)

func advertise(addr *net.TCPAddr, fingerprint [32]byte) (func(), error) {
	if addr.IP.IsLoopback() {
		return func() {}, nil
	}
	iface, protocol, err := avahiInterface(addr)
	if err != nil {
		return nil, err
	}
	host, err := os.Hostname()
	if err != nil {
		return nil, err
	}
	host = strings.Map(func(r rune) rune {
		if r >= 'a' && r <= 'z' || r >= 'A' && r <= 'Z' || r >= '0' && r <= '9' || r == '-' {
			return r
		}
		return '-'
	}, strings.SplitN(host, ".", 2)[0])
	if len(host) > 50 {
		host = host[:50]
	}
	name := fmt.Sprintf("%s (%x)", host, fingerprint[:4])

	bus, err := dbus.ConnectSystemBus()
	if err != nil {
		return nil, err
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	var groupPath dbus.ObjectPath
	server := bus.Object("org.freedesktop.Avahi", "/")
	err = server.CallWithContext(ctx, "org.freedesktop.Avahi.Server.EntryGroupNew", 0).Store(&groupPath)
	if err == nil {
		group := bus.Object("org.freedesktop.Avahi", groupPath)
		err = group.CallWithContext(ctx, "org.freedesktop.Avahi.EntryGroup.AddService", 0,
			iface, protocol, uint32(0), name, "_veylthread._tcp", "", "",
			uint16(addr.Port), [][]byte{[]byte("id=" + wireEncoding.EncodeToString(fingerprint[:]))}).Err
		if err == nil {
			err = group.CallWithContext(ctx, "org.freedesktop.Avahi.EntryGroup.Commit", 0).Err
		}
	}
	if err != nil {
		bus.Close()
		return nil, err
	}
	return func() { bus.Close() }, nil
}

func avahiInterface(addr *net.TCPAddr) (iface, protocol int32, err error) {
	// Avahi uses -1 for any interface/protocol, 0 for IPv4 and 1 for IPv6.
	iface, protocol = -1, -1
	if addr.IP.To4() != nil {
		protocol = 0
	}
	if addr.IP.IsUnspecified() {
		return iface, protocol, nil
	}
	if protocol == -1 {
		protocol = 1
	}
	interfaces, err := net.Interfaces()
	if err != nil {
		return 0, 0, err
	}
	for _, candidate := range interfaces {
		if addr.Zone != "" && candidate.Name != addr.Zone {
			continue
		}
		addrs, err := candidate.Addrs()
		if err != nil {
			return 0, 0, err
		}
		for _, address := range addrs {
			if network, ok := address.(*net.IPNet); ok && network.IP.Equal(addr.IP) {
				return int32(candidate.Index), protocol, nil
			}
		}
	}
	return 0, 0, fmt.Errorf("no local interface with address %s", addr.IP)
}
