package network

/*
#cgo CFLAGS: -x objective-c -fblocks -fobjc-arc
#cgo LDFLAGS: -framework Network -framework Foundation
#include <Network/Network.h>
#include <dispatch/dispatch.h>

static int rsssplat_wifi_unmetered(void) {
 __block int allowed = 0;
 __block int completed = 0;
 dispatch_semaphore_t ready = dispatch_semaphore_create(0);
 nw_path_monitor_t monitor = nw_path_monitor_create();
 nw_path_monitor_set_queue(monitor, dispatch_queue_create("org.splatworks.rsssplat.network", DISPATCH_QUEUE_SERIAL));
 nw_path_monitor_set_update_handler(monitor, ^(nw_path_t path) {
  if (completed) return;
  completed = 1;
  allowed = nw_path_get_status(path) == nw_path_status_satisfied &&
   nw_path_uses_interface_type(path, nw_interface_type_wifi) &&
   !nw_path_is_expensive(path) && !nw_path_is_constrained(path);
  dispatch_semaphore_signal(ready);
 });
 nw_path_monitor_start(monitor);
 long result = dispatch_semaphore_wait(ready, dispatch_time(DISPATCH_TIME_NOW, 3 * NSEC_PER_SEC));
 nw_path_monitor_cancel(monitor);
 return result == 0 ? allowed : 0;
}
*/
import "C"

// Native path flags identify Wi-Fi, Low Data Mode and expensive connections.
// Unknown paths fail closed without contacting a host.
func WiFiUnmetered() bool { return C.rsssplat_wifi_unmetered() != 0 }
