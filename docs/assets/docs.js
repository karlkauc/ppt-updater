/*
 * PPT Updater documentation: theme toggle, menu on small screens, current section in the table of contents
 * and full-text search. The search index (search-index.js next to the page) is a script, not JSON, so the
 * search also works for pages opened from disk (help in the application).
 */
(function () {
  "use strict";
  var root = document.documentElement;

  var theme = document.querySelector(".theme-toggle");
  if (theme) {
    theme.addEventListener("click", function () {
      var dark = root.dataset.theme ? root.dataset.theme === "dark"
          : matchMedia("(prefers-color-scheme: dark)").matches;
      root.dataset.theme = dark ? "light" : "dark";
      try { localStorage.setItem("docs-theme", root.dataset.theme); } catch (e) { /* private mode */ }
    });
  }

  var menu = document.querySelector(".menu-toggle");
  if (menu) {
    menu.addEventListener("click", function () {
      var open = document.body.classList.toggle("menu-open");
      menu.setAttribute("aria-expanded", String(open));
    });
  }

  // current section of this page in the table of contents
  if ("IntersectionObserver" in window) {
    var links = {};
    document.querySelectorAll(".toc li.current a[href*='#']").forEach(function (a) {
      links[a.getAttribute("href").split("#")[1]] = a;
    });
    var current = null;
    var observer = new IntersectionObserver(function (entries) {
      entries.forEach(function (e) {
        if (!e.isIntersecting || !links[e.target.id]) return;
        if (current) current.removeAttribute("aria-current");
        current = links[e.target.id];
        current.setAttribute("aria-current", "location");
      });
    }, { rootMargin: "-56px 0px -70% 0px" });
    document.querySelectorAll("main h2[id], main h3[id]").forEach(function (h) { observer.observe(h); });
  }

  // --- search ---------------------------------------------------------------------------------------
  var input = document.getElementById("search");
  var results = document.getElementById("search-results");
  if (!input || !results) return;
  var waiting = null;

  function load(then) {
    if (window.PPT_SEARCH) { then(); return; }
    if (waiting) { waiting.push(then); return; }
    waiting = [then];
    var script = document.createElement("script");
    script.src = "search-index.js";
    script.onload = function () {
      var callbacks = waiting;
      waiting = null;
      callbacks.forEach(function (callback) { callback(); });
    };
    document.head.appendChild(script);
  }

  function escape(text) {
    return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
  }

  function snippet(text, term) {
    var i = text.toLowerCase().indexOf(term);
    if (i < 0) return escape(text.slice(0, 140));
    var start = Math.max(0, i - 60);
    var part = (start > 0 ? "…" : "") + text.slice(start, i + term.length + 80) + "…";
    var j = part.toLowerCase().indexOf(term);
    return escape(part.slice(0, j)) + "<mark>" + escape(part.slice(j, j + term.length)) + "</mark>"
        + escape(part.slice(j + term.length));
  }

  function search() {
    var query = input.value.trim().toLowerCase();
    if (query.length < 2) { results.hidden = true; return; }
    var terms = query.split(/\s+/);
    var hits = [];
    window.PPT_SEARCH.forEach(function (entry) {
      var title = entry.t.toLowerCase();
      var text = entry.x.toLowerCase();
      var score = 0;
      for (var k = 0; k < terms.length; k++) {
        var inTitle = title.indexOf(terms[k]) >= 0;
        var inText = text.indexOf(terms[k]) >= 0;
        if (!inTitle && !inText) return;
        score += (inTitle ? 10 : 0) + (inText ? 1 : 0);
      }
      hits.push({ entry: entry, score: score });
    });
    hits.sort(function (a, b) { return b.score - a.score; });
    if (!hits.length) {
      results.innerHTML = "<p class=\"none\">" + escape(input.dataset.none) + "</p>";
    } else {
      results.innerHTML = hits.slice(0, 15).map(function (hit) {
        var e = hit.entry;
        return "<a href=\"" + e.p + ".html#" + e.a + "\"><strong>" + escape(e.t) + "</strong><small>"
            + escape(e.n) + "</small><span>" + snippet(e.x, terms[0]) + "</span></a>";
      }).join("");
    }
    results.hidden = false;
  }

  input.addEventListener("input", function () { load(search); });
  input.addEventListener("focus", function () { load(function () {}); });
  input.addEventListener("keydown", function (e) {
    if (e.key === "Escape") { input.value = ""; results.hidden = true; }
    if (e.key === "Enter") {
      var first = results.querySelector("a");
      if (first) location.href = first.getAttribute("href");
    }
  });
  results.addEventListener("click", function () { results.hidden = true; });
  document.addEventListener("click", function (e) {
    if (!e.target.closest(".search")) results.hidden = true;
  });
})();
