package app

import (
	"net/http"
	"strings"

	"rsssplat/internal/storage/mediacache"
)

const localMediaPrefix = "/local-media/"

// NewMediaHandler serves locally cached offline images & favicons strictly from mediacache.
// Requests outside /local-media/ return 404 so Wails falls through to embedded assets.
func NewMediaHandler(cache *mediacache.Cache) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet && r.Method != http.MethodHead {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		if !strings.HasPrefix(r.URL.Path, localMediaPrefix) {
			http.NotFound(w, r)
			return
		}
		filename := strings.TrimPrefix(r.URL.Path, localMediaPrefix)
		data, contentType, err := cache.ReadSafe(filename)
		if err != nil {
			http.NotFound(w, r)
			return
		}
		w.Header().Set("Content-Type", contentType)
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("Cache-Control", "public, max-age=31536000, immutable")
		w.WriteHeader(http.StatusOK)
		if r.Method == http.MethodGet {
			_, _ = w.Write(data)
		}
	})
}
