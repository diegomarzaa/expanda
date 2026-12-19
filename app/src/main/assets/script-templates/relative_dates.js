// Turns relative dates into real ones, in English and Spanish:
//   today / hoy, tomorrow / mañana, yesterday / ayer, day after tomorrow / pasado mañana,
//   in 3 days / en 3 días, in 2 weeks / en 2 semanas, next friday / el próximo viernes.
// Dates come out as dd/mm/yyyy (mm/dd/yyyy on US English). Add your language to WORDS.
function transform(text, ctx) {
  const WORDS = {
    dayAfterTomorrow: ["day after tomorrow", "pasado mañana"],
    today: ["today", "hoy"],
    tomorrow: ["tomorrow", "mañana"],
    yesterday: ["yesterday", "ayer"],
    days: ["days?", "días?", "dias?"],
    weeks: ["weeks?", "semanas?"],
    in: ["in", "en"],
    next: ["next", "el próximo", "el proximo", "próximo", "proximo", "la próxima", "próxima"],
  };
  const WEEKDAYS = [
    ["sunday", "domingo"], ["monday", "lunes"], ["tuesday", "martes"], ["wednesday", "miércoles|miercoles"],
    ["thursday", "jueves"], ["friday", "viernes"], ["saturday", "sábado|sabado"],
  ];
  const any = (list) => "(?:" + list.join("|") + ")";
  const word = (pattern) => new RegExp("(?<!\\p{L})" + pattern + "(?!\\p{L})", "giu");
  const today = new Date();
  today.setHours(12, 0, 0, 0);
  const plus = (days) => format(new Date(today.getTime() + days * 86400000), ctx.locale);

  return text
    .replace(word(any(WORDS.in) + "\\s+(\\d+)\\s+" + any(WORDS.weeks)), (_, n) => plus(7 * n))
    .replace(word(any(WORDS.in) + "\\s+(\\d+)\\s+" + any(WORDS.days)), (_, n) => plus(Number(n)))
    .replace(word(any(WORDS.next) + "\\s+" + any(WEEKDAYS.flat())), (match) => {
      const day = WEEKDAYS.findIndex((names) => new RegExp(names.join("|"), "iu").test(match));
      return plus(((day - today.getDay() + 6) % 7) + 1);
    })
    .replace(word(any(WORDS.dayAfterTomorrow)), () => plus(2))
    .replace(word(any(WORDS.today)), () => plus(0))
    .replace(word(any(WORDS.tomorrow)), () => plus(1))
    .replace(word(any(WORDS.yesterday)), () => plus(-1));
}

function format(date, locale) {
  const two = (n) => String(n).padStart(2, "0");
  const [d, m, y] = [two(date.getDate()), two(date.getMonth() + 1), date.getFullYear()];
  return /^en-US/i.test(locale) ? m + "/" + d + "/" + y : d + "/" + m + "/" + y;
}
