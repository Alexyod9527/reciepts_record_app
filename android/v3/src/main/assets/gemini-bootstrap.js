(function (root, factory) {
  var api = factory();
  if (typeof module !== "undefined" && module.exports) module.exports = api;
  if (root && root.document) api.install(root);
})(typeof window !== "undefined" ? window : globalThis, function () {
  function labelKey(text) {
    return String(text || "").replace(/\s+/g, "").replace(/（[^）]*）/g, "").replace(/\([^)]*\)/g, "");
  }

  function matchControl(controls, key) {
    for (var i = 0; i < controls.length; i++) {
      if (controls[i].key === key) return controls[i];
    }
    return null;
  }

  function install(win) {
    if (win.__geminiReady) return;
    win.__geminiReady = true;
    var doc = win.document;

    var style = doc.createElement("style");
    style.textContent = ""
      + "#readStatus{margin:0;padding:10px 16px;background:#ffedd5;color:#9a3412;font-size:.95rem;}"
      + "#readStatus[hidden]{display:none;}";
    doc.head.appendChild(style);

    var banner = doc.createElement("p");
    banner.id = "readStatus";
    banner.hidden = true;
    var header = doc.querySelector("header");
    if (header && header.parentNode) header.parentNode.insertBefore(banner, header.nextSibling);

    function makeButton(label, onClick) {
      var button = doc.createElement("button");
      button.type = "button";
      button.className = "ghost";
      button.textContent = label;
      button.addEventListener("click", onClick);
      return button;
    }

    var toolbar = doc.querySelector(".toolbar");
    if (toolbar && win.ReceiptCapture) {
      toolbar.insertBefore(makeButton("相簿辨識", function () { win.ReceiptCapture.pickPhoto(); }), toolbar.firstChild);
      toolbar.insertBefore(makeButton("拍照辨識", function () { win.ReceiptCapture.takePhoto(); }), toolbar.firstChild);
    }

    function collectControls() {
      var form = doc.getElementById("editorForm");
      var controls = [];
      if (!form) return controls;
      var labels = form.querySelectorAll("label");
      for (var i = 0; i < labels.length; i++) {
        var id = labels[i].getAttribute("for");
        var element = id ? doc.getElementById(id) : null;
        if (!element) continue;
        controls.push({ key: labelKey(labels[i].textContent), element: element, editable: true });
      }
      var spans = form.querySelectorAll(".computed span");
      for (var j = 0; j < spans.length; j++) {
        var parent = spans[j].parentElement;
        var strong = parent ? parent.querySelector("strong") : null;
        controls.push({ key: labelKey(spans[j].textContent), element: strong || spans[j], editable: false });
      }
      return controls;
    }

    function findControl(key) {
      var found = matchControl(collectControls(), key);
      return found ? found.element : null;
    }

    function setControl(element, value) {
      element.value = value || "";
      element.dispatchEvent(new Event("input", { bubbles: true }));
    }

    function hintNode() {
      var hint = doc.getElementById("readHint");
      if (!hint) {
        hint = doc.createElement("p");
        hint.id = "readHint";
        hint.className = "hint";
        var anchor = doc.querySelector("#editorForm .hint");
        if (anchor && anchor.parentNode) anchor.parentNode.insertBefore(hint, anchor);
      }
      return hint;
    }

    win.setReadStatus = function (message) {
      var text = message ? String(message) : "";
      banner.hidden = !text;
      banner.textContent = text;
    };

    win.installReceiptSchema = function (schema) {
      win.__receiptSchema = schema;
    };

    win.openKeySettings = function () {
      if (typeof win.openSideDrawer === "function") win.openSideDrawer("settings");
    };

    win.openManualEntry = function () {
      var dialog = doc.getElementById("editor");
      if (dialog && dialog.open) dialog.close();
      var add = doc.getElementById("addBtn");
      if (add) add.click();
      var title = doc.getElementById("editorTitle");
      if (title) title.textContent = "新增行程";
    };

    win.applyGeminiResult = function (payload) {
      var data = typeof payload === "string" ? JSON.parse(payload) : (payload || {});
      var schema = win.__receiptSchema || {};
      var order = schema["x-fieldOrder"] || Object.keys(schema.properties || {});
      var dialog = doc.getElementById("editor");
      if (dialog && dialog.open) dialog.close();
      var add = doc.getElementById("addBtn");
      if (add) add.click();
      var title = doc.getElementById("editorTitle");
      if (title) title.textContent = "請核對讀取結果";
      var missing = [];
      var printedTotal = "";
      order.forEach(function (key) {
        var present = Object.prototype.hasOwnProperty.call(data, key) && data[key] != null;
        var raw = present ? String(data[key]).trim() : "";
        if (!raw) missing.push(key);
        var found = matchControl(collectControls(), key);
        if (!found || !found.element) return;
        if (found.editable) {
          var shown = raw;
          var kind = schema.properties && schema.properties[key] ? schema.properties[key]["x-kind"] : "";
          if (kind === "date" && win.ReceiptDates && win.ReceiptDates.toDisplay) {
            shown = win.ReceiptDates.toDisplay(raw) || raw;
          }
          setControl(found.element, shown);
        }
        else if (raw) printedTotal = raw;
      });
      var hint = hintNode();
      if (hint) {
        var message = "以下係讀取建議，請核對。撳「儲存」先會入帳，撳「取消」就唔會儲存。";
        if (missing.length) message += " 未讀到：" + missing.join("、") + "。";
        if (printedTotal) message += " 收據上讀到的總收費係 " + printedTotal + "。";
        hint.textContent = message;
      }
      var focus = findControl("上貨點");
      if (focus && focus.focus) focus.focus();
    };
  }

  return { labelKey: labelKey, matchControl: matchControl, install: install };
});
