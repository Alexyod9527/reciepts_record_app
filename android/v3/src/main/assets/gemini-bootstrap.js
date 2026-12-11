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
      + "#readStatus[hidden]{display:none;}"
      + "#keySettings{width:min(520px,calc(100% - 20px));}"
      + "#keySettings .dialog-body{padding:16px;}"
      + "#keySettings h2{margin:0 0 12px;font-size:1.15rem;}"
      + "#keySettings input{font-size:16px;min-height:44px;}"
      + "#keySettings .row-actions{display:flex;flex-wrap:wrap;gap:8px;margin-top:12px;}";
    doc.head.appendChild(style);

    var headerNote = doc.querySelector("header p");
    if (headerNote) {
      headerNote.textContent = "可以拍照或從相簿讀取收據。讀取要用你自己嘅 API 金鑰同網絡。紀錄同金鑰只留喺呢部機，請核對後先儲存。";
    }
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
      toolbar.insertBefore(makeButton("設定", function () { win.openKeySettings(); }), toolbar.firstChild);
      toolbar.insertBefore(makeButton("相簿辨識", function () { win.ReceiptCapture.pickPhoto(); }), toolbar.firstChild);
      toolbar.insertBefore(makeButton("拍照辨識", function () { win.ReceiptCapture.takePhoto(); }), toolbar.firstChild);
    }

    var settings = doc.createElement("dialog");
    settings.id = "keySettings";
    settings.innerHTML = ""
      + "<form method='dialog' class='dialog-body'>"
      + "<h2>設定</h2>"
      + "<label for='apiKey'>Gemini API 金鑰</label>"
      + "<input id='apiKey' type='password' autocomplete='off' autocapitalize='off' spellcheck='false' placeholder='貼上你自己嘅 API 金鑰'>"
      + "<p class='hint' id='keyHint'>金鑰只會儲存在呢部機，唔會寫入匯出檔。只有讀取收據先需要網絡。</p>"
      + "<div class='row-actions'>"
      + "<button type='button' id='toggleKey' class='ghost'>顯示金鑰</button>"
      + "<button type='button' id='saveKey' class='primary'>儲存金鑰</button>"
      + "<button type='button' id='closeKey' class='ghost'>關閉</button>"
      + "</div></form>";
    doc.body.appendChild(settings);

    var keyInput = settings.querySelector("#apiKey");
    var keyHint = settings.querySelector("#keyHint");
    settings.querySelector("#closeKey").addEventListener("click", function () { settings.close(); });
    settings.querySelector("#toggleKey").addEventListener("click", function (event) {
      var button = event.currentTarget;
      if (keyInput.type === "password") {
        keyInput.type = "text";
        if (!keyInput.value && win.ReceiptSettings && win.ReceiptSettings.getKey) {
          keyInput.value = win.ReceiptSettings.getKey() || "";
        }
        button.textContent = "隱藏金鑰";
      } else {
        keyInput.type = "password";
        button.textContent = "顯示金鑰";
      }
    });
    settings.querySelector("#saveKey").addEventListener("click", function () {
      if (!win.ReceiptSettings || !win.ReceiptSettings.saveKey(keyInput.value)) {
        keyHint.textContent = "請貼上有效嘅 API 金鑰。金鑰只會留喺呢部機。";
        return;
      }
      keyInput.value = "";
      keyInput.type = "password";
      settings.querySelector("#toggleKey").textContent = "顯示金鑰";
      keyHint.textContent = "金鑰已儲存在呢部機，唔會寫入匯出檔。";
    });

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
      keyHint.textContent = "金鑰只會儲存在呢部機，唔會寫入匯出檔。只有讀取收據先需要網絡。";
      if (typeof settings.showModal === "function") settings.showModal();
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
