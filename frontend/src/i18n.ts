let dictionary: Record<string, string> = {};

export function setLanguage(code: string, strings: Record<string, string> | null): void {
  dictionary = strings || {};
  const lang = code === 'en_US' || code === 'custom' ? 'en' : code;
  document.documentElement.lang = lang;
  document.documentElement.dir = ['ar', 'ur'].includes(lang) ? 'rtl' : 'ltr';
}

export function t(source: string): string {
  return dictionary[source] ?? source;
}

// All pack/custom strings are text, including inside HTML template literals.
export function th(source: string): string {
  return t(source).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]!));
}
