(function () {
  if (window.__ocrReady) return;
  window.__ocrReady = true;

  var headerNote = document.querySelector("header p");
  if (headerNote) {
    headerNote.textContent = "可以拍照或從相簿辨識收據。資料只留喺呢部機，請核對後先儲存。";
  }

  function makeButton(label, onClick) {
    var button = document.createElement("button");
    button.type = "button";
    button.className = "ghost";
    button.textContent = label;
    button.addEventListener("click", onClick);
    return button;
  }

  var toolbar = document.querySelector(".toolbar");
  if (toolbar && window.ReceiptCapture) {
    toolbar.insertBefore(makeButton("相簿辨識", function () {
      window.ReceiptCapture.pickPhoto();
    }), toolbar.firstChild);
    toolbar.insertBefore(makeButton("拍照辨識", function () {
      window.ReceiptCapture.takePhoto();
    }), toolbar.firstChild);
  }

  function setValue(id, value) {
    var el = document.getElementById(id);
    if (!el) return;
    el.value = value || "";
    el.dispatchEvent(new Event("input", { bubbles: true }));
  }

  window.applyOcrProposal = function (proposal) {
    var data = typeof proposal === "string" ? JSON.parse(proposal) : proposal;
    var dialog = document.getElementById("editor");
    if (dialog && dialog.open) dialog.close();
    document.getElementById("addBtn").click();
    document.getElementById("editorTitle").textContent = "請核對辨識結果";
    if (data.date) setValue("fDate", data.date);
    setValue("fStart", data.startTime);
    setValue("fEnd", data.endTime);
    setValue("fPickup", data.pickup);
    setValue("fDropoff", data.dropoff);
    setValue("fNote", data.note);
    setValue("fFare", data.fare);
    setValue("fTunnel", data.tunnel);
    setValue("fParking", data.parking);
    setValue("fOther", data.other);

    var hint = document.getElementById("ocrHint");
    if (!hint) {
      hint = document.createElement("p");
      hint.id = "ocrHint";
      hint.className = "hint";
      var anchor = document.querySelector("#editorForm .hint");
      if (anchor) anchor.parentNode.insertBefore(hint, anchor);
    }
    var message = "以下係辨識建議，請核對。撳「儲存」先會入帳，撳「取消」就唔會儲存。手寫字可能認錯。";
    if (data.totalHint) message += " 收據上讀到的總收費係 " + data.totalHint + "。";
    hint.textContent = message;
    var focus = document.getElementById("fPickup");
    if (focus) focus.focus();
  };
})();
