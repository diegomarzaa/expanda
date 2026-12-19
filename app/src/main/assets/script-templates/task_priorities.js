// Sorts a Markdown task list by priority: "!!!" first, then "!!", "!", the rest,
// and finished tasks "- [x]" at the bottom. A summary goes on top; running it again
// refreshes the summary instead of adding another. Lines that are not tasks stay on top.
function transform(text) {
  const SUMMARY = /^\*\*\d+ pending · \d+ done\*\*$/;
  const lines = text.split("\n").filter((line) => !SUMMARY.test(line.trim()));
  const tasks = lines.filter((line) => /^\s*[-*] \[[ xX]\]/.test(line));
  const other = lines.filter((line) => !tasks.includes(line) && line.trim() !== "");
  const done = (line) => /\[[xX]\]/.test(line);
  const priority = (line) => (line.match(/!+\s*$/) || [""])[0].trim().length;
  const sorted = tasks
    .map((line, index) => ({ line, index }))
    .sort((a, b) =>
      done(a.line) - done(b.line) ||
      priority(b.line) - priority(a.line) ||
      a.index - b.index)
    .map((task) => task.line);
  const pending = tasks.filter((line) => !done(line)).length;
  const summary = "**" + pending + " pending · " + (tasks.length - pending) + " done**";
  return [summary, "", ...other, ...sorted].join("\n");
}
