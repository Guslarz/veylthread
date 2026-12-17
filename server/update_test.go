package main

import (
	"errors"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"testing"
)

func TestReleaseServerAsset(t *testing.T) {
	asset := releaseAsset{
		Name: "veylthread-server-0.10.0-linux-armv7.tar.gz", Size: 1, State: "uploaded",
		Digest: "sha256:" + strings.Repeat("a", 64),
		URL:    "https://github.com/" + releaseRepo + "/releases/download/v0.10.0/veylthread-server-0.10.0-linux-armv7.tar.gz",
	}
	release := githubRelease{Tag: "v0.10.0", Assets: []releaseAsset{asset}}
	for _, current := range []string{"0.10.0", "0.10.1", "dev"} {
		if got, err := release.serverAsset(current, "armv7"); got.Name != "" || err != nil {
			t.Errorf("installed %s: got %+v, %v", current, got, err)
		}
	}
	if got, err := release.serverAsset("0.9.9", "armv7"); got != asset || err != nil {
		t.Errorf("newer matching release: got %+v, %v", got, err)
	}
	if _, err := release.serverAsset("0.9.9", "arm64"); err == nil {
		t.Error("accepted a release missing the correct architecture")
	}
	release.Assets[0].Digest = ""
	if _, err := release.serverAsset("0.9.9", "armv7"); err == nil {
		t.Error("accepted an asset missing its digest")
	}
}

type updateTransport func(*http.Request) (*http.Response, error)

func (transport updateTransport) RoundTrip(request *http.Request) (*http.Response, error) {
	return transport(request)
}

func TestDownloadServerRejectsCorruptArchive(t *testing.T) {
	client := &http.Client{Transport: updateTransport(func(*http.Request) (*http.Response, error) {
		return &http.Response{StatusCode: http.StatusOK, Body: io.NopCloser(strings.NewReader("bad archive"))}, nil
	})}
	asset := releaseAsset{URL: "https://github.com/" + releaseRepo, Size: 11, Digest: "sha256:" + strings.Repeat("a", 64)}
	if err := downloadServer(client, asset, filepath.Join(t.TempDir(), "server.tgz")); err == nil {
		t.Fatal("accepted a corrupt archive of the expected length")
	}
}

func TestReplaceServerRollsBackOnFailedRestart(t *testing.T) {
	dir := t.TempDir()
	installed, staged := filepath.Join(dir, "server"), filepath.Join(dir, "staged")
	for path, content := range map[string]string{installed: "old", staged: "new"} {
		if err := os.WriteFile(path, []byte(content), 0755); err != nil {
			t.Fatal(err)
		}
	}
	var calls []string
	err := replaceServer(installed, staged, func(action string) (string, error) {
		calls = append(calls, action)
		if action == "is-active" {
			return "active", nil
		}
		if len(calls) == 2 {
			return "", errors.New("restart failed")
		}
		return "", nil
	})
	if err == nil || !reflect.DeepEqual(calls, []string{"is-active", "restart", "restart"}) {
		t.Fatalf("got %v with systemctl calls %v", err, calls)
	}
	if data, err := os.ReadFile(installed); err != nil || string(data) != "old" {
		t.Fatalf("failed to restore executable: %q, %v", data, err)
	}
}
