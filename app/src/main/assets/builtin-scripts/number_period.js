// Rewrites every number with GROUP between thousands and DECIMAL before decimals.
// It reads 1.234,5 / 1,234.5 / 1 234,5 alike: one lone separator is the decimal mark,
// except "1,234", and repeated ones are thousands.
function transform(text) {
  const GROUP = ".";
  const DECIMAL = ",";
  return text.replace(/(?<![\p{L}\d])[-+]?\d[\d.,]*(?![\p{L}\d])/gu, (raw) => {
    const number = parse(raw);
    if (number === null) return raw;
    const [whole, fraction] = number.split(".");
    const sign = whole.startsWith("-") ? "-" : "";
    const grouped = whole.replace("-", "").replace(/\B(?=(\d{3})+(?!\d))/g, GROUP);
    return sign + grouped + (fraction ? DECIMAL + fraction : "");
  });
}

function parse(raw) {
  const commas = raw.split(",").length - 1;
  const dots = raw.split(".").length - 1;
  let decimal = -1;
  if (commas && dots) decimal = Math.max(raw.lastIndexOf(","), raw.lastIndexOf("."));
  else if (commas > 1 || dots > 1) decimal = -1;
  else if (commas === 1) decimal = /^-?\d{1,3},\d{3}$/.test(raw) ? -1 : raw.lastIndexOf(",");
  else if (dots === 1) decimal = raw.lastIndexOf(".");
  let digits = "";
  for (let i = 0; i < raw.length; i++) {
    if (/\d/.test(raw[i]) || (raw[i] === "-" && i === 0)) digits += raw[i];
    else if (i === decimal) digits += ".";
  }
  if (!/^-?\d+(\.\d*)?$/.test(digits)) return null;
  digits = digits.replace(/^(-?)0+(?=\d)/, "$1");
  return digits.includes(".") ? digits.replace(/\.?0*$/, "") : digits;
}
