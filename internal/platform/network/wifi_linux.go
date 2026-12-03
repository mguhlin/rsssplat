//go:build linux

package network

import (
	"context"
	"github.com/godbus/dbus/v5"
	"time"
)

// WiFiUnmetered fails closed when NetworkManager cannot identify the primary route.
func WiFiUnmetered() bool {
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	conn, err := dbus.ConnectSystemBus()
	if err != nil {
		return false
	}
	defer conn.Close()
	get := func(path dbus.ObjectPath, iface string) (map[string]dbus.Variant, error) {
		var values map[string]dbus.Variant
		err := conn.Object("org.freedesktop.NetworkManager", path).CallWithContext(ctx, "org.freedesktop.DBus.Properties.GetAll", 0, iface).Store(&values)
		return values, err
	}
	manager, err := get("/org/freedesktop/NetworkManager", "org.freedesktop.NetworkManager")
	if err != nil {
		return false
	}
	state, _ := manager["State"].Value().(uint32)
	metered, _ := manager["Metered"].Value().(uint32)
	path, ok := manager["PrimaryConnection"].Value().(dbus.ObjectPath)
	if !ok || path == "/" || state != 70 || (metered != 2 && metered != 4) {
		return false
	}
	active, err := get(path, "org.freedesktop.NetworkManager.Connection.Active")
	if err != nil {
		return false
	}
	kind, _ := active["Type"].Value().(string)
	return kind == "802-11-wireless"
}
