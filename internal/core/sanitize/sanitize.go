package sanitize

import (
	"bytes"
	"encoding/base64"
	"errors"
	"net/url"
	"regexp"
	"strings"

	"github.com/microcosm-cc/bluemonday"
	"golang.org/x/net/html"
)

var (
	ErrUnsafeURL = errors.New("only http and https URLs are permitted")
	localMediaRe = regexp.MustCompile(`^/local-media/[a-f0-9]{64}\.(png|jpg|webp|gif|ico)$`)
	dataImgRe    = regexp.MustCompile(`(?i)^data:image/(png|jpeg|jpg|gif|webp);base64,([a-z0-9+/=\s]+)$`)
)

// Options controls configurable tag sanitization policies.
type Options struct {
	RemoveIframe bool
	RemoveEmbed  bool
}

// ValidateExternalURL ensures a URL uses http or https with a non-empty host.
func ValidateExternalURL(raw string) (string, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", ErrUnsafeURL
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return "", ErrUnsafeURL
	}
	scheme := strings.ToLower(u.Scheme)
	if (scheme != "http" && scheme != "https") || u.Host == "" {
		return "", ErrUnsafeURL
	}
	return u.String(), nil
}

// ResolveURL resolves a potentially relative or protocol-relative reference against a base URL.
func ResolveURL(baseRaw, refRaw string) string {
	refTrim := strings.TrimSpace(refRaw)
	if refTrim == "" {
		return ""
	}
	if localMediaRe.MatchString(refTrim) {
		return refTrim
	}
	// Handle protocol-relative URLs like //cdn.example.com/img.png
	if strings.HasPrefix(refTrim, "//") {
		scheme := "https:"
		if strings.HasPrefix(strings.ToLower(strings.TrimSpace(baseRaw)), "http://") {
			scheme = "http:"
		}
		refTrim = scheme + refTrim
	}
	ref, err := url.Parse(refTrim)
	if err != nil {
		return ""
	}
	if ref.IsAbs() {
		s := strings.ToLower(ref.Scheme)
		if s == "http" || s == "https" {
			return ref.String()
		}
		return ""
	}
	base, err := url.Parse(strings.TrimSpace(baseRaw))
	if err != nil || (strings.ToLower(base.Scheme) != "http" && strings.ToLower(base.Scheme) != "https") {
		return ""
	}
	resolved := base.ResolveReference(ref)
	s := strings.ToLower(resolved.Scheme)
	if s == "http" || s == "https" {
		return resolved.String()
	}
	return ""
}

// NormalizeBeforeSanitize runs on raw feed HTML before bluemonday sanitization:
//   - Decodes inline raster data:image/...;base64,... images into local mediacache via storeBytes
//   - Promotes lazy-load image attributes (data-src, data-lazy-src, data-original)
//   - Resolves relative & protocol-relative <img src> and <a href> against baseURL
func NormalizeBeforeSanitize(rawHTML, baseURL string, storeBytes func([]byte) (string, error)) (string, []string) {
	doc, err := html.Parse(strings.NewReader("<html><body>" + rawHTML + "</body></html>"))
	if err != nil {
		return rawHTML, nil
	}
	var cachedInline []string
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			switch n.Data {
			case "img":
				src := strings.TrimSpace(getAttr(n, "src"))
				// Promote lazy-load attributes when src is absent or a tiny placeholder data URI
				if src == "" || (strings.HasPrefix(strings.ToLower(src), "data:image/") && len(src) < 200) {
					for _, lazyKey := range []string{"data-src", "data-lazy-src", "data-original", "data-orig-file"} {
						if v := strings.TrimSpace(getAttr(n, lazyKey)); v != "" {
							src = v
							break
						}
					}
				}
				if src != "" {
					if m := dataImgRe.FindStringSubmatch(src); len(m) == 3 && storeBytes != nil {
						cleanedB64 := strings.Map(func(r rune) rune {
							if r == '\r' || r == '\n' || r == ' ' || r == '\t' {
								return -1
							}
							return r
						}, m[2])
						decoded, decErr := base64.StdEncoding.DecodeString(cleanedB64)
						if decErr != nil {
							decoded, decErr = base64.RawStdEncoding.DecodeString(cleanedB64)
						}
						if decErr == nil && len(decoded) > 0 {
							if fn, putErr := storeBytes(decoded); putErr == nil && fn != "" {
								setAttr(n, "src", "/local-media/"+fn)
								removeAttr(n, "srcset")
								cachedInline = append(cachedInline, fn)
							}
						}
					} else if resolved := ResolveURL(baseURL, src); resolved != "" {
						setAttr(n, "src", resolved)
					}
				}
			case "audio", "video", "source", "iframe", "embed":
				for _, key := range []string{"src", "poster"} {
					if value := getAttr(n, key); value != "" {
						setAttr(n, key, ResolveURL(baseURL, value))
					}
				}
			case "a":
				href := strings.TrimSpace(getAttr(n, "href"))
				if href != "" && !strings.HasPrefix(href, "#") && !strings.HasPrefix(strings.ToLower(href), "mailto:") {
					if resolved := ResolveURL(baseURL, href); resolved != "" {
						setAttr(n, "href", resolved)
					}
				}
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	return renderBodyChildren(doc), cachedInline
}

// ArticleHTML sanitizes untrusted feed HTML using a strict allowlist.
// script, object, and applet tags and inline JS handlers are unconditionally stripped.
func ArticleHTML(rawHTML string, opts Options) string {
	p := bluemonday.UGCPolicy()
	p.AllowRelativeURLs(true)
	p.AllowURLSchemes("http", "https", "mailto")
	p.AllowStandardAttributes()
	p.AllowElements("figure", "figcaption", "picture", "source", "article", "section", "main", "mark", "time", "details", "summary", "hr", "video", "audio")
	p.AllowAttrs("src", "alt", "title", "width", "height", "loading", "data-orig-src").OnElements("img")
	p.AllowAttrs("src", "controls", "preload", "poster", "width", "height").OnElements("video", "audio")
	p.AllowAttrs("src", "type", "srcset", "media").OnElements("source")
	p.AllowAttrs("datetime").OnElements("time")
	p.AllowAttrs("open").OnElements("details")
	p.AllowAttrs("class").Matching(regexp.MustCompile(`^[a-zA-Z0-9_\- ]{1,80}$`)).OnElements("code", "pre", "span", "div", "p", "table", "blockquote")

	if !opts.RemoveIframe {
		p.AllowElements("iframe")
		p.AllowAttrs("src").Matching(regexp.MustCompile(`^https://[^\s"'<>]+$`)).OnElements("iframe")
		p.AllowAttrs("width", "height", "title", "allowfullscreen", "loading").OnElements("iframe")
	}
	if !opts.RemoveEmbed {
		p.AllowElements("embed")
		p.AllowAttrs("src").Matching(regexp.MustCompile(`^https://[^\s"'<>]+$`)).OnElements("embed")
		p.AllowAttrs("width", "height", "type").OnElements("embed")
	}

	cleaned := p.Sanitize(rawHTML)
	return hardenSanitizedNodes(cleaned, opts)
}

// hardenSanitizedNodes adds rel="noopener noreferrer" to links, sandboxes iframes,
// and drops broken <img> nodes with empty or invalid src so empty frames never render.
func hardenSanitizedNodes(fragment string, opts Options) string {
	doc, err := html.Parse(strings.NewReader("<html><body>" + fragment + "</body></html>"))
	if err != nil {
		return fragment
	}
	var toRemove []*html.Node
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode {
			switch n.Data {
			case "a":
				setAttr(n, "rel", "noopener noreferrer")
				setAttr(n, "target", "_blank")
			case "img":
				src := strings.TrimSpace(getAttr(n, "src"))
				if src == "" {
					toRemove = append(toRemove, n)
					return
				}
				if !localMediaRe.MatchString(src) {
					if _, err := ValidateExternalURL(src); err != nil {
						toRemove = append(toRemove, n)
						return
					}
				}
				setAttr(n, "loading", "lazy")
				setAttr(n, "referrerpolicy", "no-referrer")
			case "iframe":
				if opts.RemoveIframe {
					toRemove = append(toRemove, n)
					return
				}
				setAttr(n, "sandbox", "allow-scripts allow-same-origin")
				setAttr(n, "referrerpolicy", "strict-origin-when-cross-origin")
				setAttr(n, "allowfullscreen", "")
			case "audio", "video":
				setAttr(n, "controls", "")
				setAttr(n, "preload", "none")
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	for _, n := range toRemove {
		if n.Parent != nil {
			n.Parent.RemoveChild(n)
		}
	}
	return renderBodyChildren(doc)
}

// ExtractImageURLs finds unique resolved http/https image URLs inside an HTML snippet.
func ExtractImageURLs(fragment, baseURL string, maxImages int) []string {
	doc, err := html.Parse(strings.NewReader("<html><body>" + fragment + "</body></html>"))
	if err != nil {
		return nil
	}
	seen := make(map[string]bool)
	var out []string
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if len(out) >= maxImages {
			return
		}
		if n.Type == html.ElementNode && n.Data == "img" {
			src := getAttr(n, "src")
			if resolved := ResolveURL(baseURL, src); resolved != "" && !localMediaRe.MatchString(resolved) {
				if !seen[resolved] {
					seen[resolved] = true
					out = append(out, resolved)
				}
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	return out
}

// RewriteImages replaces remote image URLs in HTML with local cached /local-media/<file> paths.
func RewriteImages(fragment, baseURL string, urlToFile map[string]string) string {
	if len(urlToFile) == 0 {
		return fragment
	}
	doc, err := html.Parse(strings.NewReader("<html><body>" + fragment + "</body></html>"))
	if err != nil {
		return fragment
	}
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode && n.Data == "img" {
			src := getAttr(n, "src")
			resolved := ResolveURL(baseURL, src)
			if filename, ok := urlToFile[resolved]; ok && filename != "" {
				setAttr(n, "data-orig-src", resolved)
				setAttr(n, "src", "/local-media/"+filename)
				removeAttr(n, "srcset")
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	return renderBodyChildren(doc)
}

// StripToPlainText extracts readable plain text for summaries and rule/search matching.
func StripToPlainText(fragment string, maxRunes int) string {
	doc, err := html.Parse(strings.NewReader("<html><body>" + fragment + "</body></html>"))
	if err != nil {
		return strings.TrimSpace(fragment)
	}
	var b strings.Builder
	var walk func(*html.Node)
	walk = func(n *html.Node) {
		if n.Type == html.ElementNode && (n.Data == "script" || n.Data == "style") {
			return
		}
		if n.Type == html.TextNode {
			text := strings.TrimSpace(n.Data)
			if text != "" {
				if b.Len() > 0 {
					b.WriteByte(' ')
				}
				b.WriteString(text)
			}
		}
		for c := n.FirstChild; c != nil; c = c.NextSibling {
			walk(c)
		}
	}
	walk(doc)
	out := strings.Join(strings.Fields(b.String()), " ")
	if maxRunes > 0 {
		runes := []rune(out)
		if len(runes) > maxRunes {
			return string(runes[:maxRunes]) + "…"
		}
	}
	return out
}

func getAttr(n *html.Node, key string) string {
	for _, a := range n.Attr {
		if a.Key == key {
			return a.Val
		}
	}
	return ""
}

func setAttr(n *html.Node, key, val string) {
	for i := range n.Attr {
		if n.Attr[i].Key == key {
			n.Attr[i].Val = val
			return
		}
	}
	n.Attr = append(n.Attr, html.Attribute{Key: key, Val: val})
}

func removeAttr(n *html.Node, key string) {
	out := n.Attr[:0]
	for _, a := range n.Attr {
		if a.Key != key {
			out = append(out, a)
		}
	}
	n.Attr = out
}

func renderBodyChildren(doc *html.Node) string {
	var body *html.Node
	var findBody func(*html.Node)
	findBody = func(n *html.Node) {
		if n.Type == html.ElementNode && n.Data == "body" {
			body = n
			return
		}
		for c := n.FirstChild; c != nil && body == nil; c = c.NextSibling {
			findBody(c)
		}
	}
	findBody(doc)
	if body == nil {
		return ""
	}
	var buf bytes.Buffer
	for c := body.FirstChild; c != nil; c = c.NextSibling {
		_ = html.Render(&buf, c)
	}
	return buf.String()
}
