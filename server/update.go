package main

import (
	"archive/tar"
	"compress/gzip"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"regexp"
	"runtime"
	"strconv"
	"strings"
	"syscall"
	"time"
)

const releaseRepo = "Guslarz/veylthread"
const installedServer = "/usr/local/bin/veylthread-server"
const maxArchiveSize = 128 << 20

var releaseTag = regexp.MustCompile(`^v(0|[1-9][0-9]{0,3})\.(0|[1-9][0-9]{0,2})\.(0|[1-9][0-9]{0,2})$`)

type releaseAsset struct {
	Name   string
	Size   int64
	Digest string
	State  string
	URL    string `json:"browser_download_url"`
}

type githubRelease struct {
	Tag        string `json:"tag_name"`
	Draft      bool
	Prerelease bool
	Assets     []releaseAsset
}

func releaseVersionCode(tag string) int64 {
	parts := releaseTag.FindStringSubmatch(tag)
	if parts == nil {
		return 0
	}
	var code int64
	for _, part := range parts[1:] {
		number, _ := strconv.ParseInt(part, 10, 64)
		code = code*1000 + number
	}
	if code >= 2100000000 {
		return 0
	}
	return code + 1
}

func (release githubRelease) serverAsset(installed, arch string) (releaseAsset, error) {
	current, latest := releaseVersionCode("v"+installed), releaseVersionCode(release.Tag)
	if current == 0 || latest <= current || release.Draft || release.Prerelease {
		return releaseAsset{}, nil
	}
	name := fmt.Sprintf("veylthread-server-%s-linux-%s.tar.gz", release.Tag[1:], arch)
	url := "https://github.com/" + releaseRepo + "/releases/download/" + release.Tag + "/" + name
	for _, asset := range release.Assets {
		if asset.Name == name && asset.State == "uploaded" && asset.URL == url &&
			asset.Size > 0 && asset.Size <= maxArchiveSize && validDigest.MatchString(asset.Digest) {
			return asset, nil
		}
	}
	return releaseAsset{}, fmt.Errorf("release %s is missing verified asset %s", release.Tag, name)
}

var validDigest = regexp.MustCompile(`^sha256:[0-9a-f]{64}$`)

func releaseResponse(client *http.Client, url string) (*http.Response, error) {
	response, err := client.Get(url)
	if err != nil {
		return nil, err
	}
	if response.StatusCode != http.StatusOK {
		response.Body.Close()
		return nil, fmt.Errorf("GitHub returned %s for %s", response.Status, url)
	}
	return response, nil
}

func updateServer() error {
	if os.Geteuid() != 0 {
		return errors.New("run the updater as root")
	}
	arch := runtime.GOARCH
	switch arch {
	case "arm":
		arch = "armv7"
	case "arm64":
	default:
		return fmt.Errorf("automatic updates unavailable for %s", arch)
	}

	lock, err := os.OpenFile("/usr/local/bin/.veylthread-install.lock", os.O_CREATE|os.O_RDWR, 0600)
	if err != nil {
		return err
	}
	defer lock.Close()
	if err := syscall.Flock(int(lock.Fd()), syscall.LOCK_EX|syscall.LOCK_NB); err != nil {
		return fmt.Errorf("lock server installation: %w", err)
	}
	current, err := binaryVersion(installedServer)
	if err != nil || releaseVersionCode("v"+current) == 0 {
		return err
	}
	client := &http.Client{
		Timeout: 2 * time.Minute,
		CheckRedirect: func(request *http.Request, via []*http.Request) error {
			if len(via) >= 5 || request.URL.Scheme != "https" {
				return errors.New("invalid GitHub redirect")
			}
			switch request.URL.Host {
			case "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com":
				return nil
			default:
				return errors.New("unexpected GitHub redirect host")
			}
		},
	}
	response, err := releaseResponse(client, "https://api.github.com/repos/"+releaseRepo+"/releases/latest")
	if err != nil {
		return err
	}
	var release githubRelease
	err = json.NewDecoder(io.LimitReader(response.Body, 1<<20)).Decode(&release)
	response.Body.Close()
	if err != nil {
		return fmt.Errorf("read GitHub release: %w", err)
	}
	asset, err := release.serverAsset(current, arch)
	if err != nil || asset.Name == "" {
		return err
	}

	// Stage on the installation filesystem so replacement and rollback are atomic.
	stage, err := os.MkdirTemp(filepath.Dir(installedServer), ".veylthread-update-")
	if err != nil {
		return err
	}
	defer os.RemoveAll(stage)
	archive := filepath.Join(stage, "server.tar.gz")
	if err := downloadServer(client, asset, archive); err != nil {
		return err
	}
	next := filepath.Join(stage, "veylthread-server")
	member := asset.Name[:len(asset.Name)-len(".tar.gz")] + "/veylthread-server"
	if err := extractServer(archive, member, next); err != nil {
		return err
	}
	if got, err := binaryVersion(next); err != nil || "v"+got != release.Tag {
		return fmt.Errorf("downloaded executable version does not match %s (got %q, error %v)", release.Tag, got, err)
	}
	if err := replaceServer(installedServer, next, systemctl); err != nil {
		return err
	}
	fmt.Printf("Updated Veylthread server from %s to %s\n", current, release.Tag[1:])
	return nil
}

func downloadServer(client *http.Client, asset releaseAsset, destination string) error {
	response, err := releaseResponse(client, asset.URL)
	if err != nil {
		return err
	}
	defer response.Body.Close()
	file, err := os.Create(destination)
	if err != nil {
		return err
	}
	hash := sha256.New()
	size, err := io.Copy(io.MultiWriter(file, hash), io.LimitReader(response.Body, asset.Size+1))
	if err = errors.Join(err, file.Close()); err != nil {
		return err
	}
	if size != asset.Size || "sha256:"+hex.EncodeToString(hash.Sum(nil)) != asset.Digest {
		return errors.New("downloaded archive size or SHA-256 digest differs from the release")
	}
	return nil
}

func extractServer(archive, member, destination string) error {
	file, err := os.Open(archive)
	if err != nil {
		return err
	}
	defer file.Close()
	compressed, err := gzip.NewReader(file)
	if err != nil {
		return err
	}
	defer compressed.Close()
	reader := tar.NewReader(io.LimitReader(compressed, 2*maxArchiveSize))
	for {
		header, err := reader.Next()
		if err == io.EOF {
			return errors.New("server executable missing from archive")
		}
		if err != nil {
			return err
		}
		if header.Name != member {
			continue
		}
		if header.Typeflag != tar.TypeReg || header.Size <= 0 || header.Size > maxArchiveSize {
			return errors.New("invalid server executable in archive")
		}
		out, err := os.OpenFile(destination, os.O_WRONLY|os.O_CREATE|os.O_EXCL, 0755)
		if err != nil {
			return err
		}
		_, err = io.Copy(out, reader)
		return errors.Join(err, out.Sync(), out.Close())
	}
}

func binaryVersion(path string) (string, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	output, err := exec.CommandContext(ctx, path, "--version").Output()
	return strings.TrimSpace(string(output)), err
}

func replaceServer(installed, next string, control func(string) (string, error)) error {
	state, err := control("is-active")
	if err != nil && state != "inactive" && state != "failed" {
		return err
	}
	previous := filepath.Join(filepath.Dir(next), "previous")
	if err := os.Link(installed, previous); err != nil {
		return fmt.Errorf("back up server executable: %w", err)
	}
	if err := os.Rename(next, installed); err != nil {
		return err
	}
	if state != "active" {
		return nil
	}
	_, err = control("restart")
	if err == nil {
		time.Sleep(3 * time.Second)
		_, err = control("is-active")
	}
	if err == nil {
		return nil
	}
	if rollbackErr := os.Rename(previous, installed); rollbackErr != nil {
		return errors.Join(err, fmt.Errorf("restore previous executable: %w", rollbackErr))
	}
	_, restartErr := control("restart")
	return errors.Join(fmt.Errorf("updated service failed; restored previous executable: %w", err), restartErr)
}

func systemctl(action string) (string, error) {
	ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
	defer cancel()
	output, err := exec.CommandContext(ctx, "systemctl", action, "veylthread.service").CombinedOutput()
	if err != nil {
		return strings.TrimSpace(string(output)), fmt.Errorf("systemctl %s: %w (%s)", action, err, output)
	}
	return strings.TrimSpace(string(output)), nil
}
