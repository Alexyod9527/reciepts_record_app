(function (root, factory) {
  var api = factory();
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  if (root) root.ReceiptPdf = api;
})(typeof window !== "undefined" ? window : globalThis, function () {
  var HEADERS = ["日期", "開始時間", "結束時間", "上貨點", "落貨點", "備註", "車費", "隧道費", "停車場費", "其他費用", "總收費"];
  var WEIGHTS = [2.35, 1.2, 1.2, 2.2, 2.2, 1.8, 1.0, 1.0, 1.2, 1.15, 1.1];
  var PAGE = { width: 841.89, height: 595.28 };
  var FONT_FAMILY = '"WenQuanYi Micro Hei", "Droid Sans Fallback", "Noto Sans CJK TC", "Noto Sans HK", sans-serif';

  function num(value) {
    if (value === "" || value == null) return 0;
    var n = Number(String(value).replace(/,/g, "").trim());
    return isFinite(n) ? n : 0;
  }

  function text(value) {
    return value == null ? "" : String(value);
  }

  function feeText(value) {
    var n = num(value);
    if (!n) return "";
    return String(Math.round(n * 100) / 100);
  }

  function totalText(value) {
    var n = Math.round(num(value) * 100) / 100;
    return String(n);
  }

  function displayDate(year, month, day) {
    function pad(value) { return String(value).padStart(2, "0"); }
    return pad(day) + "/" + pad(month) + "/" + year;
  }

  function serialToDisplay(serial) {
    var utc = Date.UTC(1899, 11, 30) + Math.round(serial) * 86400000;
    var date = new Date(utc);
    return displayDate(date.getUTCFullYear(), date.getUTCMonth() + 1, date.getUTCDate());
  }

  function formatPdfDate(value) {
    if (value == null || value === "") return "";
    if (typeof value === "number" && isFinite(value)) return serialToDisplay(value);
    var raw = String(value).trim();
    if (!raw) return "";
    var iso = raw.match(/(\d{4})-(\d{2})-(\d{2})/);
    if (iso) return displayDate(Number(iso[1]), Number(iso[2]), Number(iso[3]));
    var zh = raw.match(/(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*日/);
    if (zh) return displayDate(Number(zh[1]), Number(zh[2]), Number(zh[3]));
    var dmy = raw.match(/^(\d{1,2})\/(\d{1,2})\/(\d{4})$/);
    if (dmy) return displayDate(Number(dmy[3]), Number(dmy[2]), Number(dmy[1]));
    if (/^\d{4,6}(?:\.0+)?$/.test(raw)) {
      var serial = Number(raw);
      if (serial >= 20000 && serial <= 80000) return serialToDisplay(serial);
    }
    return raw;
  }

  function tableFromEntries(entries) {
    var list = Array.isArray(entries) ? entries : [];
    var rows = [];
    var sums = [0, 0, 0, 0, 0];
    list.forEach(function (entry) {
      var fare = num(entry.fare);
      var tunnel = num(entry.tunnel);
      var parking = num(entry.parking);
      var other = num(entry.other);
      var total = fare + tunnel + parking + other;
      sums[0] += fare;
      sums[1] += tunnel;
      sums[2] += parking;
      sums[3] += other;
      sums[4] += total;
      rows.push([
        formatPdfDate(entry.date),
        text(entry.startTime),
        text(entry.endTime),
        text(entry.pickup),
        text(entry.dropoff),
        text(entry.note),
        feeText(fare),
        feeText(tunnel),
        feeText(parking),
        feeText(other),
        totalText(total)
      ]);
    });
    rows.push([
      "", "", "", "", "", "總數",
      feeText(sums[0]), feeText(sums[1]), feeText(sums[2]), feeText(sums[3]), totalText(sums[4])
    ]);
    return {
      title: "收據記帳",
      subtitle: "共 " + list.length + " 筆",
      headers: HEADERS.slice(),
      weights: WEIGHTS.slice(),
      rows: rows
    };
  }

  function wrapText(value, maxWidth, fontSize, measure) {
    var chars = Array.from(String(value || ""));
    if (!chars.length) return [""];
    var lines = [];
    var line = "";
    for (var i = 0; i < chars.length; i++) {
      var next = line + chars[i];
      if (!line || measure(next, fontSize) <= maxWidth) line = next;
      else {
        lines.push(line);
        line = chars[i];
      }
    }
    if (line) lines.push(line);
    return lines;
  }

  function layoutAt(model, page, measure, fontSize) {
    var margin = page.margin;
    var innerW = page.width - margin * 2;
    var weightSum = 0;
    model.weights.forEach(function (weight) { weightSum += weight; });
    var colW = model.weights.map(function (weight) { return innerW * weight / weightSum; });
    var pad = Math.max(2, fontSize * 0.28);
    var lineH = fontSize * 1.28;
    var y = margin;
    var title = { text: model.title, x: margin, y: y, size: fontSize * 1.25 };
    y += fontSize * 1.7;
    var subtitle = { text: model.subtitle, x: margin, y: y, size: fontSize * 0.85 };
    y += fontSize * 1.15 + fontSize * 0.45;
    var rows = [];
    var overflow = false;

    function pushRow(cells, kind) {
      var wrapped = cells.map(function (value, index) {
        var inner = Math.max(1, colW[index] - pad * 2);
        var lines = wrapText(value, inner, fontSize, measure);
        var tooWide = false;
        lines.forEach(function (line) {
          var width = measure(line, fontSize);
          var chars = Array.from(line).length;
          if (chars > 1 && width > inner + 0.5) tooWide = true;
          if (chars === 1 && width > inner + 1) tooWide = true;
        });
        return { lines: lines, tooWide: tooWide };
      });
      var maxLines = 1;
      wrapped.forEach(function (cell) {
        if (cell.lines.length > maxLines) maxLines = cell.lines.length;
        if (cell.tooWide) overflow = true;
      });
      var height = maxLines * lineH + pad * 2;
      var x = margin;
      var painted = wrapped.map(function (cell, index) {
        var item = {
          text: String(cells[index] == null ? "" : cells[index]),
          lines: cell.lines,
          x: x,
          y: y,
          w: colW[index],
          h: height,
          kind: kind
        };
        x += colW[index];
        return item;
      });
      rows.push({ y: y, h: height, kind: kind, cells: painted });
      y += height;
    }

    pushRow(model.headers, "header");
    model.rows.forEach(function (row, index) {
      pushRow(row, index === model.rows.length - 1 ? "total" : "body");
    });
    var right = margin;
    if (rows.length && rows[0].cells.length) {
      var last = rows[0].cells[rows[0].cells.length - 1];
      right = last.x + last.w;
    }
    var fits = !overflow && y <= page.height - margin + 0.5 && right <= page.width - margin + 0.5;
    return {
      fontSize: fontSize,
      fontFamily: FONT_FAMILY,
      pageWidth: page.width,
      pageHeight: page.height,
      landscape: page.width > page.height,
      fits: fits,
      margin: margin,
      pad: pad,
      lineH: lineH,
      title: title,
      subtitle: subtitle,
      rows: rows,
      columnCount: model.headers.length,
      rowCount: rows.length
    };
  }

  function layoutTable(model, page, measure) {
    var best = null;
    var low = 0.8;
    var high = 22;
    for (var i = 0; i < 18; i++) {
      var mid = (low + high) / 2;
      var attempt = layoutAt(model, page, measure, mid);
      if (attempt.fits) {
        best = attempt;
        low = mid;
      } else {
        high = mid;
      }
    }
    if (best) return best;
    for (var size = 0.7; size >= 0.2; size -= 0.1) {
      var smaller = layoutAt(model, page, measure, size);
      if (smaller.fits) return smaller;
    }
    return layoutAt(model, page, measure, 0.2);
  }

  function paint(ctx, layout) {
    ctx.textBaseline = "top";
    ctx.fillStyle = "#c2410c";
    ctx.font = "700 " + layout.title.size + "px " + layout.fontFamily;
    ctx.fillText(layout.title.text, layout.title.x, layout.title.y);
    ctx.fillStyle = "#78716c";
    ctx.font = layout.subtitle.size + "px " + layout.fontFamily;
    ctx.fillText(layout.subtitle.text, layout.subtitle.x, layout.subtitle.y);
    layout.rows.forEach(function (row) {
      row.cells.forEach(function (cell) {
        if (cell.kind === "header") ctx.fillStyle = "#ffedd5";
        else if (cell.kind === "total") ctx.fillStyle = "#f4efe8";
        else ctx.fillStyle = "#ffffff";
        ctx.fillRect(cell.x, cell.y, cell.w, cell.h);
        ctx.strokeStyle = "#d6d3d1";
        ctx.lineWidth = 1;
        ctx.strokeRect(cell.x, cell.y, cell.w, cell.h);
        ctx.fillStyle = "#1c1917";
        ctx.font = (cell.kind === "header" ? "700 " : "") + layout.fontSize + "px " + layout.fontFamily;
        cell.lines.forEach(function (line, index) {
          ctx.fillText(line, cell.x + layout.pad, cell.y + layout.pad + index * layout.lineH);
        });
      });
    });
  }

  function drawTable(canvas, model) {
    var page = {
      width: Math.round(PAGE.width * 2),
      height: Math.round(PAGE.height * 2),
      margin: 56
    };
    canvas.width = page.width;
    canvas.height = page.height;
    var ctx = canvas.getContext("2d");
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, page.width, page.height);
    var measure = function (value, fontSize) {
      ctx.font = fontSize + "px " + FONT_FAMILY;
      return ctx.measureText(String(value || "")).width;
    };
    var layout = layoutTable(model, page, measure);
    paint(ctx, layout);
    return layout;
  }

  function asBytes(value) {
    if (value instanceof Uint8Array) return value;
    if (Array.isArray(value)) return Uint8Array.from(value);
    throw new Error("需要位元組");
  }

  function utf8(value) {
    return new TextEncoder().encode(value);
  }

  function concat(parts) {
    var length = 0;
    parts.forEach(function (part) { length += part.length; });
    var out = new Uint8Array(length);
    var offset = 0;
    parts.forEach(function (part) {
      out.set(part, offset);
      offset += part.length;
    });
    return out;
  }

  function pad10(number) {
    var text = String(number);
    while (text.length < 10) text = "0" + text;
    return text;
  }

  function jpegToPdf(jpegBytes, pixelWidth, pixelHeight) {
    var jpeg = asBytes(jpegBytes);
    var header = utf8("%PDF-1.4\n%\xFF\xFF\xFF\xFF\n");
    var content = "q\n" + PAGE.width + " 0 0 " + PAGE.height + " 0 0 cm\n/Im1 Do\nQ\n";
    var objects = [
      utf8("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"),
      utf8("2 0 obj\n<< /Type /Pages /Count 1 /Kids [3 0 R] >>\nendobj\n"),
      utf8("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + PAGE.width + " " + PAGE.height + "] /Contents 4 0 R /Resources << /XObject << /Im1 5 0 R >> >> >>\nendobj\n"),
      utf8("4 0 obj\n<< /Length " + utf8(content).length + " >>\nstream\n" + content + "endstream\nendobj\n")
    ];
    var imageDict = utf8("5 0 obj\n<< /Type /XObject /Subtype /Image /Width " + pixelWidth + " /Height " + pixelHeight + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpeg.length + " >>\nstream\n");
    var imageEnd = utf8("\nendstream\nendobj\n");
    var chunks = [header];
    var offsets = [0];
    var cursor = header.length;
    objects.forEach(function (object) {
      offsets.push(cursor);
      chunks.push(object);
      cursor += object.length;
    });
    offsets.push(cursor);
    chunks.push(imageDict, jpeg, imageEnd);
    cursor += imageDict.length + jpeg.length + imageEnd.length;
    var xref = "xref\n0 6\n0000000000 65535 f \n";
    for (var i = 1; i <= 5; i++) xref += pad10(offsets[i]) + " 00000 n \n";
    xref += "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + cursor + "\n%%EOF\n";
    chunks.push(utf8(xref));
    return concat(chunks);
  }

  function latin1(bytes) {
    var out = "";
    for (var i = 0; i < bytes.length; i++) out += String.fromCharCode(bytes[i]);
    return out;
  }

  function findBytes(bytes, pattern) {
    for (var i = 0; i <= bytes.length - pattern.length; i++) {
      var found = true;
      for (var j = 0; j < pattern.length; j++) {
        if (bytes[i + j] !== pattern[j]) {
          found = false;
          break;
        }
      }
      if (found) return i;
    }
    return -1;
  }

  function pdfInfo(bytes) {
    var data = asBytes(bytes);
    var jpegAt = findBytes(data, [0xff, 0xd8]);
    var head = latin1(jpegAt < 0 ? data : data.subarray(0, jpegAt));
    var box = head.match(/\/MediaBox\s*\[\s*([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s+([0-9.]+)\s*\]/);
    var pages = (head.match(/\/Type\s*\/Page(?!s)/g) || []).length;
    return {
      pages: pages,
      single: pages === 1 && /\/Count\s+1\b/.test(head),
      width: box ? Number(box[3]) : 0,
      height: box ? Number(box[4]) : 0,
      landscape: !!(box && Number(box[3]) > Number(box[4]))
    };
  }

  function dataUrlToBytes(dataUrl) {
    var comma = String(dataUrl || "").indexOf(",");
    var b64 = comma >= 0 ? dataUrl.slice(comma + 1) : String(dataUrl || "");
    var binary = atob(b64);
    var out = new Uint8Array(binary.length);
    for (var i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i) & 255;
    return out;
  }

  function bytesToBase64(bytes) {
    var data = asBytes(bytes);
    var chunks = [];
    var size = 0x8000;
    for (var i = 0; i < data.length; i += size) {
      var slice = data.subarray(i, i + size);
      chunks.push(String.fromCharCode.apply(null, slice));
    }
    return btoa(chunks.join(""));
  }

  return {
    HEADERS: HEADERS,
    PAGE: PAGE,
    formatPdfDate: formatPdfDate,
    tableFromEntries: tableFromEntries,
    layoutTable: layoutTable,
    drawTable: drawTable,
    jpegToPdf: jpegToPdf,
    pdfInfo: pdfInfo,
    dataUrlToBytes: dataUrlToBytes,
    bytesToBase64: bytesToBase64
  };
});
