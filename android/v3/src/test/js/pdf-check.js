const assert = require("assert");
const fs = require("fs");
const path = require("path");
const pdf = require("../../main/assets/pdf-table.js");
const fill = require("../../main/assets/gemini-bootstrap.js");
const dates = require("../../main/assets/date-format.js");
assert.strictEqual(dates.toDisplay("2026-10-02"), "02/10/2026");
assert.strictEqual(dates.toIso("02/10/2026"), "2026-10-02");
assert.strictEqual(dates.toIso("2/10/2026"), "2026-10-02");
assert.notStrictEqual(dates.toDisplay("2026-10-02"), "10/02/2026");

function measure(text, fontSize) {
  return Array.from(String(text || "")).length * fontSize;
}

function page() {
  return { width: Math.round(pdf.PAGE.width * 2), height: Math.round(pdf.PAGE.height * 2), margin: 56 };
}

const sample = [
  {
    date: "2026-12-11",
    startTime: "13:30",
    endTime: "15:20",
    pickup: "新蒲崗東蒲收場",
    dropoff: "沙田",
    note: "有電梯",
    fare: 550,
    tunnel: 0,
    parking: 41,
    other: 0
  },
  {
    date: 46367,
    startTime: "09:00",
    endTime: "10:00",
    pickup: "倉庫",
    dropoff: "旺角",
    note: "",
    fare: 100,
    tunnel: 20,
    parking: 0,
    other: 5
  }
];

assert.strictEqual(pdf.formatPdfDate("2026-12-11"), "11/12/2026");
assert.strictEqual(pdf.formatPdfDate("2026-10-02"), "02/10/2026");
assert.notStrictEqual(pdf.formatPdfDate("2026-10-02"), "10/02/2026");
assert.strictEqual(pdf.formatPdfDate(46367), "11/12/2026");
assert.strictEqual(pdf.formatPdfDate("46367"), "11/12/2026");
assert.notStrictEqual(pdf.formatPdfDate("2026-12-11"), "46367");
assert.notStrictEqual(pdf.formatPdfDate(46367), "46367");

const model = pdf.tableFromEntries(sample);
assert.strictEqual(model.title, "運輸記錄");
assert.deepStrictEqual(model.headers, pdf.HEADERS);
assert.strictEqual(model.rows[0][0], "11/12/2026");
assert.strictEqual(model.rows[1][0], "11/12/2026");
assert.ok(!JSON.stringify(model.rows).includes("46367"));
assert.strictEqual(model.rows[0][6], "550");
assert.strictEqual(model.rows[0][8], "41");
assert.strictEqual(model.rows[0][10], "591");
assert.strictEqual(model.rows[model.rows.length - 1][5], "總數");

function assertFits(layout, expectedRows) {
  assert.ok(layout.landscape, "page is landscape");
  assert.ok(layout.pageWidth > layout.pageHeight);
  assert.strictEqual(layout.columnCount, 11);
  assert.strictEqual(layout.rowCount, expectedRows);
  assert.ok(layout.fits, "table fits on one page at font " + layout.fontSize);
  layout.rows.forEach(function (row) {
    assert.strictEqual(row.cells.length, 11);
    const last = row.cells[row.cells.length - 1];
    assert.ok(last.x + last.w <= layout.pageWidth - layout.margin + 0.6);
    assert.ok(row.y + row.h <= layout.pageHeight - layout.margin + 0.6);
  });
}

assertFits(pdf.layoutTable(model, page(), measure), sample.length + 2);

const many = [];
for (let i = 0; i < 40; i++) {
  many.push({
    date: "2026-12-11",
    startTime: "08:00",
    endTime: "09:30",
    pickup: "觀塘成業街" + i,
    dropoff: "沙田第一城",
    note: i % 3 === 0 ? "備註" : "",
    fare: 80 + i,
    tunnel: 15,
    parking: 0,
    other: 0
  });
}
const manyLayout = pdf.layoutTable(pdf.tableFromEntries(many), page(), measure);
assertFits(manyLayout, 42);
assert.ok(!JSON.stringify(pdf.tableFromEntries(many).rows).includes("46367"));

const jpeg = Uint8Array.of(0xff, 0xd8, 0xff, 0xd9);
const bytes = pdf.jpegToPdf(jpeg, 8, 4);
const info = pdf.pdfInfo(bytes);
assert.ok(info.single, "one PDF page");
assert.ok(info.landscape);
assert.ok(info.width > info.height);
assert.ok(bytes[0] === 0x25 && bytes[1] === 0x50);
let start = -1;
for (let i = 0; i < bytes.length - 1; i++) {
  if (bytes[i] === 0xff && bytes[i + 1] === 0xd8) {
    start = i;
    break;
  }
}
assert.ok(start > 0);
assert.strictEqual(bytes[start + 1], 0xd8);

const labels = [
  ["日期（日/月/年）", "fDate", true],
  ["開始時間（24 小時制）", "fStart", true],
  ["結束時間（24 小時制）", "fEnd", true],
  ["上貨點", "fPickup", true],
  ["落貨點", "fDropoff", true],
  ["備註", "fNote", true],
  ["車費", "fFare", true],
  ["隧道費", "fTunnel", true],
  ["停車場費", "fParking", true],
  ["其他費用", "fOther", true],
  ["總收費", "fTotal", false]
];
const controls = labels.map(function (item) {
  return { key: fill.labelKey(item[0]), id: item[1], editable: item[2] };
});
pdf.HEADERS.forEach(function (key, index) {
  const found = fill.matchControl(controls, key);
  assert.ok(found, key);
  assert.strictEqual(found.id, labels[index][1]);
  assert.strictEqual(found.editable, labels[index][2]);
});
assert.strictEqual(fill.labelKey("開始時間（24 小時制）"), "開始時間");

const bootstrap = fs.readFileSync(path.join(__dirname, "../../main/assets/gemini-bootstrap.js"), "utf8");
assert.ok(!bootstrap.includes("fDate"));
assert.ok(!bootstrap.includes("vendor"));
const html = fs.readFileSync(path.join(__dirname, "../../main/assets/receipt-ledger.html"), "utf8");
assert.ok(html.includes('id="exportFormat"'));
assert.ok(html.includes(">PDF<"));
const formatBlock = html.match(/<select id="exportFormat"[\s\S]*?<\/select>/);
assert.ok(formatBlock);
const optionValues = [...formatBlock[0].matchAll(/<option value="([^"]+)"([^>]*)>/g)];
assert.strictEqual(optionValues[0][1], "pdf");
assert.ok(optionValues[0][2].includes("selected"));
assert.deepStrictEqual(optionValues.map((item) => item[1]), ["pdf", "xlsx", "csv", "json"]);
const mainAt = html.indexOf("<main>");
const drawerHtml = html.slice(0, mainAt);
const mainHtml = html.slice(mainAt, html.indexOf("</main>", mainAt));
assert.ok(drawerHtml.includes('id="sideDrawer"'));
assert.ok(drawerHtml.includes("使用說明"));
assert.ok(drawerHtml.includes('id="helpToggle"'));
assert.ok(drawerHtml.includes('id="settingsHeading"'));
assert.ok(drawerHtml.includes('id="helpPanel" hidden') || drawerHtml.includes('id="helpPanel" class="drawer-panel" hidden'));
assert.ok(drawerHtml.includes('id="apiKey"'));
assert.ok(!drawerHtml.includes('id="keyGemini"'));
assert.ok(!drawerHtml.includes('id="keyXai"'));
assert.ok(!drawerHtml.includes('id="keyHkust"'));
assert.ok(html.includes('id="readPopup"'));
assert.ok(html.includes('id="importConfirm"'));
assert.ok(html.includes('id="repoLink"'));
assert.ok(html.includes("<title>運輸記錄</title>"));
assert.ok(html.includes("<h1>運輸記錄</h1>"));
assert.ok(html.includes('sheet name="運輸記錄"'));
assert.ok(html.includes('運輸記錄_" + stamp + ".pdf"'));
assert.ok(html.includes('運輸記錄_" + stamp + ".xlsx"'));
assert.ok(html.includes('運輸記錄_" + stamp + ".csv"'));
assert.ok(html.includes("運輸記錄備份.json"));
assert.ok(html.includes("讀取緊收據，請稍等"));
assert.ok(!html.includes("收據記帳"));
assert.ok(html.includes('href="https://github.com/Alexyod9527/reciepts_record_app"'));
assert.ok(html.includes("GitHub：下載最新版本同說明"));
assert.ok(html.includes("匯入會取代而家 app 入面嘅全部行程。確定？"));
assert.ok(bootstrap.includes("readPopup"));
assert.ok(drawerHtml.includes('value="hkust"'));
assert.ok(drawerHtml.includes('id="hkustModel"'));
assert.ok(!drawerHtml.includes('type="range"'));
assert.ok(!html.includes("滑桿"));
const modelBlock = drawerHtml.match(/<select id="hkustModel"[\s\S]*?<\/select>/);
assert.ok(modelBlock);
const modelValues = [...modelBlock[0].matchAll(/<option value="([^"]+)"([^>]*)>/g)];
assert.deepStrictEqual(modelValues.map((item) => item[1]), ["gemini-2.5-flash", "gpt-4o", "qwen/qwen3.8-max"]);
assert.ok(modelValues[0][2].includes("selected"));
const providerBlock = drawerHtml.match(/<select id="providerSelect"[\s\S]*?<\/select>/);
assert.ok(providerBlock);
assert.deepStrictEqual(
  [...providerBlock[0].matchAll(/<option value="([^"]+)"/g)].map((item) => item[1]),
  ["gemini", "xai", "hkust"]
);
assert.ok(!/groq|openrouter/i.test(html));
assert.ok(!mainHtml.includes("使用說明"));
assert.ok(!mainHtml.includes("API 金鑰"));
assert.ok(bootstrap.includes("openSideDrawer"));
assert.ok(!bootstrap.includes("keySettings"));
assert.ok(!html.includes('id="exportXlsx"'));
assert.ok(!html.includes('id="exportCsv"'));
assert.ok(!html.includes('id="exportBackup"'));
assert.ok(html.includes("excelDateSerial"));
assert.ok(!html.includes('type="date"'));
assert.ok(html.includes("02/10/2026"));
assert.ok(html.includes('var STORAGE_KEY = "receipt-ledger-v1"'));
assert.ok(!/gogo/i.test(html + bootstrap));

console.log("pdf and fill checks passed");
