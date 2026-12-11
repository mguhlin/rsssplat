//go:build !linux && !windows && !darwin

package network

func WiFiUnmetered() bool { return false }
