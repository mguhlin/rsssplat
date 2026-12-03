//go:build windows

package network

import (
	"context"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"
)

// Use the system's primary Internet profile and cost, independent of interface names/language.
func WiFiUnmetered() bool {
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	shell := filepath.Join(os.Getenv("SystemRoot"), "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
	const script = `$ErrorActionPreference='Stop';[Windows.Networking.Connectivity.NetworkInformation,Windows,ContentType=WindowsRuntime] > $null;$p=[Windows.Networking.Connectivity.NetworkInformation]::GetInternetConnectionProfile();if($null -ne $p -and $p.IsWlanConnectionProfile -and $p.GetNetworkConnectivityLevel().ToString() -eq 'InternetAccess'){$c=$p.GetConnectionCost();if($c.NetworkCostType.ToString() -eq 'Unrestricted' -and -not $c.Roaming -and -not $c.OverDataLimit -and -not $c.BackgroundDataUsageRestricted){'allowed'}}`
	cmd := exec.CommandContext(ctx, shell, "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	output, err := cmd.Output()
	return err == nil && strings.TrimSpace(string(output)) == "allowed"
}
