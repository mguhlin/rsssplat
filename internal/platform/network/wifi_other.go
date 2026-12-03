//go:build !linux && !windows

package network

func WiFiUnmetered() bool { return false }
