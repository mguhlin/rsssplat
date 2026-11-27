//go:build ignore
package main
import("encoding/json";"os";"rsssplat/internal/core/model")
func main(){json.NewEncoder(os.Stdout).Encode(model.DefaultSettings())}
