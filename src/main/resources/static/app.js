// faux-person-web's page script. The page works without it; it adds what a
// plain form can't do: the Random button, the seed history, the Copy buttons, a Zip
// checkbox that's off for HTML, where it does nothing, a row's card on hover on
// Names, and a dialog for the row clicked on People (to copy the person) and on
// Companies (to make people who work for the company), and an About dialog
// from the version under the panel.
// The seed history stays in this browser (localStorage). The server never sees it.
(function () {
  "use strict";

  var MAX_SEEDS = 20;
  var kind = document.body.getAttribute("data-kind");
  var seedBox = document.getElementById("seed");
  var history = document.getElementById("seed-history");
  var random = document.getElementById("random");
  var shown = document.getElementById("shown-seed");
  var storeKey = "faux-person-web.seeds." + kind;

  function readSeeds() {
    try {
      var seeds = JSON.parse(window.localStorage.getItem(storeKey) || "[]");
      return Array.isArray(seeds) ? seeds.filter(function (s) { return /^-?\d+$/.test(s); }) : [];
    } catch (e) {
      return [];
    }
  }

  function writeSeeds(seeds) {
    try {
      window.localStorage.setItem(storeKey, JSON.stringify(seeds.slice(0, MAX_SEEDS)));
    } catch (e) {
      // Storage blocked or full: the history just isn't kept.
    }
  }

  // Remember the seed behind the rows on screen, newest first.
  if (shown && /^-?\d+$/.test(shown.textContent)) {
    var seed = shown.textContent;
    writeSeeds([seed].concat(readSeeds().filter(function (s) { return s !== seed; })));
  }

  if (history) {
    readSeeds().forEach(function (s) {
      var option = document.createElement("option");
      option.value = s;
      history.appendChild(option);
    });
  }

  if (random && seedBox) {
    random.hidden = false;
    random.addEventListener("click", function () {
      seedBox.value = "";
      seedBox.focus();
    });
  }

  var format = document.getElementById("format");
  var zip = document.getElementById("zip");
  if (format && zip) {
    // Ticked by default, so a file comes with its data credit. Off for HTML,
    // and back to the person's last choice for any other format.
    var wantZip = zip.defaultChecked;
    zip.addEventListener("change", function () {
      wantZip = zip.checked;
    });
    var syncZip = function () {
      zip.disabled = format.value === "html";
      zip.checked = !zip.disabled && wantZip;
    };
    format.addEventListener("change", syncZip);
    // Going back to the page can restore another format after this script ran.
    window.addEventListener("pageshow", syncZip);
    syncZip();
  }

  var copySeed = document.getElementById("copy-seed");
  var seedCopied = document.getElementById("seed-copied");
  if (copySeed && seedCopied && shown && navigator.clipboard) {
    var seedTimer;
    copySeed.hidden = false;
    copySeed.addEventListener("click", function () {
      navigator.clipboard.writeText(shown.textContent).then(function () {
        copySeed.classList.add("copied");
        copySeed.title = "Copied";
        seedCopied.textContent = "Seed copied";
        window.clearTimeout(seedTimer);
        seedTimer = window.setTimeout(function () {
          copySeed.classList.remove("copied");
          copySeed.title = "Copy seed";
          seedCopied.textContent = "";
        }, 1500);
      });
    });
  }

  var copy = document.getElementById("copy-curl");
  var curl = document.getElementById("curl");
  if (copy && curl && navigator.clipboard) {
    copy.hidden = false;
    copy.addEventListener("click", function () {
      navigator.clipboard.writeText(curl.textContent).then(function () {
        copy.textContent = "Copied";
        window.setTimeout(function () { copy.textContent = "Copy"; }, 1500);
      });
    });
  }

  var tbody = document.querySelector(".table-wrap tbody");
  var titles = Array.prototype.map.call(document.querySelectorAll(".table-wrap thead th"), function (th) {
    var title = th.querySelector("a span");
    return (title || th).textContent.trim();
  });
  var lines = function (row) {
    return Array.prototype.map.call(row.cells, function (cell, i) {
      return { title: titles[i] || "Column " + (i + 1), value: cell.textContent, dir: cell.getAttribute("dir") };
    });
  };
  // One field per line: a title, then its value. A native name keeps its
  // direction: right to left for Hebrew or Arabic.
  var fillFields = function (dl, row) {
    dl.textContent = "";
    return lines(row).map(function (line) {
      var dt = document.createElement("dt");
      var dd = document.createElement("dd");
      dt.textContent = line.title;
      dd.textContent = line.value;
      if (line.dir) {
        dd.dir = line.dir;
      }
      dl.appendChild(dt);
      dl.appendChild(dd);
      return line.title + ": " + line.value;
    }).join("\n");
  };

  // On People and Companies, a row under the mouse is highlighted, and clicking it
  // (or Enter or Space on it) opens it in a dialog the page writes. The script
  // makes the rows focusable and fills the dialog in. A drag to select text
  // isn't a click on the row.
  var clickRows = function (selector, open) {
    Array.prototype.forEach.call(tbody.querySelectorAll(selector), function (row) {
      row.tabIndex = 0;
      row.setAttribute("aria-haspopup", "dialog");
      row.classList.add("clickable");
    });
    tbody.addEventListener("click", function (e) {
      var row = e.target.closest(selector);
      if (row && !String(window.getSelection ? window.getSelection() : "")) {
        open(row);
      }
    });
    tbody.addEventListener("keydown", function (e) {
      var row = e.target.closest(selector);
      if (row && e.target === row && (e.key === "Enter" || e.key === " ")) {
        e.preventDefault();
        open(row);
      }
    });
  };
  var canShowModal = function (dialog) {
    return tbody && dialog && typeof dialog.showModal === "function";
  };
  // A click outside a dialog, on its backdrop, closes it. The press must start
  // outside too, so selecting text inside and letting go outside doesn't.
  var closeOnBackdrop = function (dialog) {
    var outside = function (e) {
      var box = dialog.getBoundingClientRect();
      return e.target === dialog && (e.clientX < box.left || e.clientX > box.right
        || e.clientY < box.top || e.clientY > box.bottom);
    };
    var pressedOutside = false;
    dialog.addEventListener("pointerdown", function (e) {
      pressedOutside = outside(e);
    });
    dialog.addEventListener("click", function (e) {
      if (pressedOutside && outside(e)) {
        dialog.close();
      }
      pressedOutside = false;
    });
  };

  // Companies: the dialog makes people who work for the company. Generate opens
  // the People page with that company as everyone's employer, and Close closes
  // it. The company goes by its seed and position, never its name.
  var companyDialog = document.getElementById("company-dialog");
  if (canShowModal(companyDialog)) {
    var dialogTitle = document.getElementById("company-dialog-title");
    var dialogFields = document.getElementById("company-fields");
    var dialogEmployer = document.getElementById("company-employer");
    clickRows("tr[data-employer]", function (row) {
      fillFields(dialogFields, row);
      dialogTitle.textContent = row.cells.length ? row.cells[0].textContent : "Company";
      dialogEmployer.value = row.getAttribute("data-employer");
      companyDialog.showModal();
    });
    document.getElementById("company-close").addEventListener("click", function () {
      companyDialog.close();
    });
    closeOnBackdrop(companyDialog);
    // Generate closes the dialog, and the form goes on to the People page.
    companyDialog.querySelector("form").addEventListener("submit", function () {
      companyDialog.close();
    });
  }

  // People: the dialog shows the person, with Copy, which copies the fields as
  // "Title: value" lines, and Close, which closes it. Copy shows only where the
  // browser offers clipboard access.
  var personDialog = document.getElementById("person-dialog");
  if (canShowModal(personDialog)) {
    var personTitle = document.getElementById("person-dialog-title");
    var personFields = document.getElementById("person-fields");
    var personCopy = document.getElementById("person-copy");
    var personCopied = document.getElementById("person-copied");
    var personText = "", personTimer;
    var personCopyDone = function (label, status) {
      personCopy.textContent = label;
      personCopied.textContent = status;
      window.clearTimeout(personTimer);
      personTimer = window.setTimeout(function () {
        personCopy.textContent = "Copy";
        personCopied.textContent = "";
      }, 1500);
    };
    personCopy.hidden = !navigator.clipboard;

    // The person's Employer opens their employer in the company dialog, which
    // shows the same fields as a row on the Companies page, and closes this one.
    var employerDialog = document.getElementById("employer-dialog");
    var EMPLOYER_FIELDS = [["Name", "Employer"], ["City", "Employer city"], ["State", "Employer state"],
      ["Country", "Employer country"], ["Domain", "Employer domain"]];
    var linkEmployer = function (row) {
      if (!employerDialog || typeof employerDialog.showModal !== "function") {
        return;
      }
      var at = titles.indexOf("Employer");
      var dd = at < 0 ? null : personFields.querySelectorAll("dd")[at];
      if (!dd || !dd.textContent) {
        return;
      }
      var link = document.createElement("button");
      link.type = "button";
      link.className = "link-button";
      link.setAttribute("aria-haspopup", "dialog");
      link.title = "Show this company";
      link.textContent = dd.textContent;
      dd.textContent = "";
      dd.appendChild(link);
      link.addEventListener("click", function () {
        var fields = document.getElementById("employer-fields");
        fields.textContent = "";
        EMPLOYER_FIELDS.forEach(function (pair) {
          var i = titles.indexOf(pair[1]);
          var dt = document.createElement("dt");
          var value = document.createElement("dd");
          dt.textContent = pair[0];
          value.textContent = i < 0 || !row.cells[i] ? "" : row.cells[i].textContent;
          fields.appendChild(dt);
          fields.appendChild(value);
        });
        document.getElementById("employer-dialog-title").textContent = link.textContent;
        // Generate names the employer by this person's place among the page's people. When
        // everyone shares one employer, the rows carry no place and the page names it instead.
        var position = document.getElementById("employer-position");
        if (position && row.hasAttribute("data-person")) {
          position.value = row.getAttribute("data-person");
        }
        personDialog.close();
        employerDialog.showModal();
      });
    };
    if (employerDialog) {
      document.getElementById("employer-close").addEventListener("click", function () {
        employerDialog.close();
      });
      closeOnBackdrop(employerDialog);
      // Generate closes the dialog, and the form goes on to the People page.
      var employerForm = employerDialog.querySelector("form");
      if (employerForm) {
        employerForm.addEventListener("submit", function () {
          employerDialog.close();
        });
      }
    }

    clickRows("tr", function (row) {
      personText = fillFields(personFields, row);
      linkEmployer(row);
      var name = [row.cells[0], row.cells[1]].filter(Boolean).map(function (c) { return c.textContent; });
      personTitle.textContent = name.join(" ").trim() || "Person";
      window.clearTimeout(personTimer);
      personCopy.textContent = "Copy";
      personCopied.textContent = "";
      personDialog.showModal();
    });
    personCopy.addEventListener("click", function () {
      navigator.clipboard.writeText(personText).then(function () {
        personCopyDone("Copied", "Person copied");
      }, function () {
        personCopyDone("Copy failed", "Copy failed");
      });
    });
    document.getElementById("person-close").addEventListener("click", function () {
      personDialog.close();
    });
    closeOnBackdrop(personDialog);
  }

  // About: the version and build under the panel become a button that opens the
  // About dialog, on the page and its error page. Without the script it stays text.
  var aboutDialog = document.getElementById("about-dialog");
  var buildLabel = document.getElementById("build-label");
  if (aboutDialog && buildLabel && typeof aboutDialog.showModal === "function") {
    var aboutOpen = document.createElement("button");
    aboutOpen.type = "button";
    aboutOpen.id = "about-open";
    aboutOpen.className = "build-link";
    aboutOpen.title = "About faux-person-web";
    aboutOpen.setAttribute("aria-haspopup", "dialog");
    aboutOpen.textContent = buildLabel.textContent;
    buildLabel.replaceWith(aboutOpen);
    aboutOpen.addEventListener("click", function () {
      aboutDialog.showModal();
    });
    document.getElementById("about-close").addEventListener("click", function () {
      aboutDialog.close();
    });
    closeOnBackdrop(aboutDialog);
  }

  // Resting the mouse on a row for a second shows it in a card, one field per line,
  // with a Copy button. Touch has no hover, so it's mouse only. Names only: on
  // People and Companies a click opens the row instead.
  var HOVER_MS = 1000;
  var LEAVE_MS = 300;
  if (tbody && !companyDialog && !personDialog) {
    var card = document.createElement("div");
    card.className = "row-card";
    card.hidden = true;
    card.setAttribute("role", "group");
    card.setAttribute("aria-label", "Row details");
    var fields = document.createElement("dl");
    var copyRow = document.createElement("button");
    copyRow.type = "button";
    copyRow.className = "primary";
    copyRow.textContent = "Copy";
    copyRow.hidden = !navigator.clipboard;
    var rowCopied = document.createElement("span");
    rowCopied.className = "sr-only";
    rowCopied.setAttribute("role", "status");
    card.appendChild(fields);
    card.appendChild(copyRow);
    card.appendChild(rowCopied);
    document.body.appendChild(card);

    var showTimer, hideTimer, copyTimer, pending, shownRow, pointerX = 0, text = "";

    var hide = function () {
      window.clearTimeout(hideTimer);
      if (card.contains(document.activeElement)) {
        document.activeElement.blur();
      }
      card.hidden = true;
      if (shownRow) {
        shownRow.classList.remove("row-shown");
        shownRow = null;
      }
    };

    // Escape, a click or a resize closes the card and keeps it closed until the
    // mouse moves to another row.
    var dismissed = null;
    var dismiss = function () {
      dismissed = shownRow || pending;
      window.clearTimeout(showTimer);
      pending = null;
      hide();
    };

    var show = function (row) {
      hide();
      text = fillFields(fields, row);
      window.clearTimeout(copyTimer);
      copyRow.textContent = "Copy";
      rowCopied.textContent = "";
      shownRow = row;
      row.classList.add("row-shown");
      var viewWidth = document.documentElement.clientWidth;
      card.style.maxWidth = (viewWidth - 16) + "px";
      card.hidden = false;
      // Under the row, starting near the pointer; above it if there's no room below.
      // With room on neither side, it stays inside the window and covers part of the row.
      var box = row.getBoundingClientRect();
      var width = card.offsetWidth;
      var height = card.offsetHeight;
      var left = Math.max(8, Math.min(pointerX - 24, viewWidth - width - 8));
      // The site header sticks to the top on wide screens; the card mustn't go under it.
      var header = document.querySelector(".site-header");
      var ceiling = header && window.getComputedStyle(header).position === "sticky"
        ? header.getBoundingClientRect().bottom : 0;
      var top = box.bottom;
      if (top + height > window.innerHeight) {
        top = box.top - height >= ceiling ? box.top - height
          : Math.max(ceiling + 8, window.innerHeight - height - 8);
      }
      card.style.left = (left + window.scrollX) + "px";
      card.style.top = (top + window.scrollY) + "px";
    };

    var later = function () {
      window.clearTimeout(hideTimer);
      hideTimer = window.setTimeout(hide, LEAVE_MS);
    };

    tbody.addEventListener("pointerover", function (e) {
      if (e.pointerType !== "mouse") {
        return;
      }
      var row = e.target.closest("tr");
      pointerX = e.clientX;
      // Dragging to select text doesn't open a card.
      if (e.buttons !== 0) {
        window.clearTimeout(showTimer);
        pending = null;
        return;
      }
      if (row === shownRow) {
        window.clearTimeout(hideTimer);
        window.clearTimeout(showTimer);
        pending = null;
        return;
      }
      if (row === pending || row === dismissed) {
        return;
      }
      dismissed = null;
      window.clearTimeout(showTimer);
      pending = row;
      if (shownRow) {
        later();
      }
      showTimer = window.setTimeout(function () {
        pending = null;
        if (row.isConnected) {
          show(row);
        }
      }, HOVER_MS);
    });
    tbody.addEventListener("pointermove", function (e) {
      pointerX = e.clientX;
    });
    tbody.addEventListener("pointerleave", function () {
      window.clearTimeout(showTimer);
      pending = null;
      dismissed = null;
      if (shownRow) {
        later();
      }
    });
    // Moving from the row onto the card keeps it open; leaving the card closes it.
    card.addEventListener("pointerenter", function () {
      window.clearTimeout(hideTimer);
      window.clearTimeout(showTimer);
      pending = null;
    });
    card.addEventListener("pointerleave", later);
    document.addEventListener("keydown", function (e) {
      if (e.key === "Escape") {
        dismiss();
      }
    });
    document.addEventListener("pointerdown", function (e) {
      if (!card.contains(e.target)) {
        dismiss();
      }
    });
    window.addEventListener("resize", dismiss);

    var copyDone = function (label, status) {
      copyRow.textContent = label;
      rowCopied.textContent = status;
      window.clearTimeout(copyTimer);
      copyTimer = window.setTimeout(function () {
        copyRow.textContent = "Copy";
        rowCopied.textContent = "";
      }, 1500);
    };
    copyRow.addEventListener("click", function () {
      navigator.clipboard.writeText(text).then(function () {
        copyDone("Copied", "Row copied");
      }, function () {
        copyDone("Copy failed", "Copy failed");
      });
    });
  }
})();
