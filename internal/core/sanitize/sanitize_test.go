package sanitize

import (
	"strings"
	"testing"
)

func TestValidateExternalURL(t *testing.T) {
	valid := []string{"https://example.com/feed.xml", "http://blog.local/rss?a=1"}
	for _, u := range valid {
		if _, err := ValidateExternalURL(u); err != nil {
			t.Errorf("expected %q to be valid, got %v", u, err)
		}
	}
	invalid := []string{"", "javascript:alert(1)", "file:///etc/passwd", "data:text/html,<script>", "ftp://example.com/a", "http://"}
	for _, u := range invalid {
		if _, err := ValidateExternalURL(u); err == nil {
			t.Errorf("expected %q to be rejected", u)
		}
	}
}

func TestArticleHTMLSanitization(t *testing.T) {
	hostile := `
		<p>Hello <b>World</b></p>
		<script>alert('xss')</script>
		<object data="evil.swf"></object>
		<applet code="Evil.class"></applet>
		<img src="javascript:alert(1)" onerror="alert(2)">
		<img src="https://example.com/pic.png" onclick="evil()">
		<a href="javascript:void(0)">bad link</a>
		<a href="https://example.com/post">good link</a>
		<iframe src="https://www.youtube.com/embed/abc"></iframe>
		<iframe src="http://insecure.example/x"></iframe>
	`

	outStrip := ArticleHTML(hostile, Options{RemoveIframe: true, RemoveEmbed: true})
	for _, forbidden := range []string{"<script", "alert(", "<object", "<applet", "onerror", "onclick", "javascript:", "<iframe"} {
		if strings.Contains(strings.ToLower(outStrip), forbidden) {
			t.Fatalf("expected %q to be stripped from output:\n%s", forbidden, outStrip)
		}
	}
	if !strings.Contains(outStrip, `https://example.com/pic.png`) {
		t.Fatalf("expected valid image src to be kept:\n%s", outStrip)
	}
	if !strings.Contains(outStrip, `rel="noopener noreferrer"`) {
		t.Fatalf("expected external link hardening:\n%s", outStrip)
	}

	outKeepIframe := ArticleHTML(hostile, Options{RemoveIframe: false, RemoveEmbed: true})
	if !strings.Contains(outKeepIframe, `https://www.youtube.com/embed/abc`) || !strings.Contains(outKeepIframe, `sandbox=`) {
		t.Fatalf("expected https iframe to remain sandboxed when allowed:\n%s", outKeepIframe)
	}
	if strings.Contains(outKeepIframe, `http://insecure.example/x`) {
		t.Fatalf("expected insecure http iframe to be stripped:\n%s", outKeepIframe)
	}
}

func TestExtractAndRewriteImages(t *testing.T) {
	htmlIn := `<p><img src="/img/a.png"><img src="https://cdn.example.com/b.jpg"></p>`
	urls := ExtractImageURLs(htmlIn, "https://blog.example.com/posts/1", 10)
	if len(urls) != 2 {
		t.Fatalf("expected 2 URLs, got %v", urls)
	}
	if urls[0] != "https://blog.example.com/img/a.png" {
		t.Fatalf("unexpected resolved URL: %s", urls[0])
	}
	hashFile := strings.Repeat("a", 64) + ".png"
	rewritten := RewriteImages(htmlIn, "https://blog.example.com/posts/1", map[string]string{
		"https://blog.example.com/img/a.png": hashFile,
	})
	if !strings.Contains(rewritten, `src="/local-media/`+hashFile+`"`) {
		t.Fatalf("expected rewritten local media src:\n%s", rewritten)
	}
}

func TestNormalizeBeforeSanitizeDataURIAndRelative(t *testing.T) {
	// 1x1 PNG base64
	tinyPNG := "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
	raw := `<p><img src="data:image/png;base64,` + tinyPNG + `"><img src="/storage/pic.jpg"><img data-src="//cdn.example.com/lazy.jpg"><img src="data:image/svg+xml;base64,PHN2Zz4="></p>`
	fakeHash := strings.Repeat("b", 64) + ".png"
	norm, cached := NormalizeBeforeSanitize(raw, "https://blog.example.com/2026/11/post", func(b []byte) (string, error) {
		if len(b) == 0 {
			t.Fatal("expected decoded PNG bytes")
		}
		return fakeHash, nil
	})
	if len(cached) != 1 || cached[0] != fakeHash {
		t.Fatalf("expected 1 cached inline data image, got %v", cached)
	}
	cleaned := ArticleHTML(norm, Options{RemoveIframe: true, RemoveEmbed: true})
	if !strings.Contains(cleaned, `/local-media/`+fakeHash) {
		t.Fatalf("expected cached inline image to survive sanitization:\n%s", cleaned)
	}
	if !strings.Contains(cleaned, `https://blog.example.com/storage/pic.jpg`) {
		t.Fatalf("expected relative image src to resolve:\n%s", cleaned)
	}
	if !strings.Contains(cleaned, `https://cdn.example.com/lazy.jpg`) {
		t.Fatalf("expected lazy data-src to promote and resolve:\n%s", cleaned)
	}
	if strings.Contains(cleaned, "svg") {
		t.Fatalf("expected SVG data URI to be removed:\n%s", cleaned)
	}
}

func FuzzArticleHTML(f *testing.F) {
	f.Add(`<p>Hello</p><script>alert(1)</script><img src="javascript:alert(1)">`)
	f.Add(`<a href="data:text/html,<script>1</script>">x</a><iframe src="javascript:1"></iframe>`)
	f.Fuzz(func(t *testing.T, input string) {
		out := ArticleHTML(input, Options{RemoveIframe: true, RemoveEmbed: true})
		low := strings.ToLower(out)
		if strings.Contains(low, "<script") || strings.Contains(low, "<object") || strings.Contains(low, "<applet") {
			t.Fatalf("forbidden tag survived sanitization: %s", out)
		}
	})
}

func TestMediaSourcesAndControls(t *testing.T) {
	raw := `<audio autoplay src="../podcast?id=7"></audio><video poster="/poster.jpg"><source src="/movie.mp4" type="video/mp4"></video><iframe src="//www.youtube.com/embed/abcdefghijk"></iframe>`
	normalized, _ := NormalizeBeforeSanitize(raw, "https://example.org/posts/entry", nil)
	out := ArticleHTML(normalized, Options{})
	for _, want := range []string{`src="https://example.org/podcast?id=7"`, `src="https://example.org/movie.mp4"`, `poster="https://example.org/poster.jpg"`, `controls=""`, `preload="none"`, `sandbox="allow-scripts allow-same-origin"`, `referrerpolicy="strict-origin-when-cross-origin"`} {
		if !strings.Contains(out, want) {
			t.Fatalf("missing %s in %s", want, out)
		}
	}
	if strings.Contains(out, "autoplay") {
		t.Fatal("media must remain user initiated")
	}
}
