package main

import (
	"embed"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"runtime"

	"github.com/wailsapp/wails/v2"
	"github.com/wailsapp/wails/v2/pkg/menu"
	"github.com/wailsapp/wails/v2/pkg/options"
	"github.com/wailsapp/wails/v2/pkg/options/assetserver"
	"github.com/wailsapp/wails/v2/pkg/options/linux"
	"github.com/wailsapp/wails/v2/pkg/options/windows"

	"rsssplat/internal/app"
	"rsssplat/internal/core/feed"
	"rsssplat/internal/storage/mediacache"
	"rsssplat/internal/storage/sqlite"
)

//go:embed all:frontend/dist
var assets embed.FS

func main() {
	dataDirFlag := flag.String("data-dir", "", "Override portable ./data directory location")
	flag.Parse()

	dataDir, err := app.ResolveDataDir(*dataDirFlag)
	if err != nil {
		fmt.Fprintf(os.Stderr, "RSSsplat: failed to initialize portable data folder: %v\n", err)
		os.Exit(1)
	}

	store, err := sqlite.Open(dataDir)
	if err != nil {
		fmt.Fprintf(os.Stderr, "RSSsplat: failed to open database: %v\n", err)
		os.Exit(1)
	}

	media, err := mediacache.New(filepath.Join(dataDir, "media"))
	if err != nil {
		_ = store.Close()
		fmt.Fprintf(os.Stderr, "RSSsplat: failed to initialize media cache: %v\n", err)
		os.Exit(1)
	}

	fetcher := feed.NewFetcher(store, media, nil)
	svc := app.NewService(store, media, fetcher, dataDir, runtime.GOOS != "darwin" && *dataDirFlag == "")
	var appMenu *menu.Menu
	if runtime.GOOS == "darwin" {
		appMenu = menu.NewMenuFromItems(menu.AppMenu(), menu.EditMenu(), menu.WindowMenu())
	}

	err = wails.Run(&options.App{
		Title:     "RSSsplat",
		Menu:      appMenu,
		Width:     1360,
		Height:    860,
		MinWidth:  900,
		MinHeight: 580,
		AssetServer: &assetserver.Options{
			Assets:  assets,
			Handler: app.NewMediaHandler(media),
		},
		BackgroundColour: &options.RGBA{R: 245, G: 247, B: 251, A: 255},
		OnStartup:        svc.Startup,
		OnShutdown:       svc.Shutdown,
		Bind: []interface{}{
			svc,
		},
		Windows: &windows.Options{
			WebviewIsTransparent: false,
			WindowIsTranslucent:  false,
			Theme:                windows.SystemDefault,
		},
		Linux: &linux.Options{
			WindowIsTranslucent: false,
			ProgramName:         "RSSsplat",
		},
	})
	if err != nil {
		fmt.Fprintf(os.Stderr, "RSSsplat error: %v\n", err)
		os.Exit(1)
	}
}
