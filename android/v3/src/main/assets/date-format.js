(function (root, factory) {
  var api = factory();
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  if (root) root.ReceiptDates = api;
})(typeof window !== "undefined" ? window : globalThis, function () {
  function pad2(value) {
    return String(value).padStart(2, "0");
  }

  function validIso(yearText, monthText, dayText) {
    var year = Number(yearText);
    var month = Number(monthText);
    var day = Number(dayText);
    if (year < 1900 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) return "";
    var date = new Date(Date.UTC(year, month - 1, day));
    if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) return "";
    return year + "-" + pad2(month) + "-" + pad2(day);
  }

  function toIso(value) {
    var text = String(value == null ? "" : value).trim();
    if (!text) return "";
    var iso = text.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
    if (iso) return validIso(iso[1], iso[2], iso[3]);
    var dmy = text.match(/^(\d{1,2})[\/.](\d{1,2})[\/.](\d{4})$/);
    if (dmy) return validIso(dmy[3], dmy[2], dmy[1]);
    var zh = text.match(/^(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*日$/);
    if (zh) return validIso(zh[1], zh[2], zh[3]);
    return "";
  }

  function toDisplay(value) {
    var iso = toIso(value);
    if (!iso) return "";
    var parts = iso.split("-");
    return parts[2] + "/" + parts[1] + "/" + parts[0];
  }

  return { toIso: toIso, toDisplay: toDisplay };
});
