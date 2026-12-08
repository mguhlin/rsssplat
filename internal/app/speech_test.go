package app

import "testing"

func TestSpeechText(t *testing.T) {
	source := `<h1>Title &amp; more</h1><p>Hello <b>reader</b>.</p><script>steal()</script><style>hidden</style><iframe>tracking</iframe><audio>unwanted</audio><p>Second<br>line. 中文 العربية</p>`
	got := speechText(source)
	want := "Title & more Hello reader. Second line. 中文 العربية"
	if got != want {
		t.Fatalf("%q != %q", got, want)
	}
}
