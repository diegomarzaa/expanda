// Re-indents JSON. Change INDENT to 4 or "\t" if you prefer.
function transform(text) {
  const INDENT = 2;
  return JSON.stringify(JSON.parse(text), null, INDENT);
}
