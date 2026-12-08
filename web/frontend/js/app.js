(() => {
  "use strict";

  const state = {
    tab: "home",
    inputMode: "url", // url | search-yt | search-tt
    mediaType: "VIDEO", // VIDEO | AUDIO | IMAGE
    tasks: new Map(),
    autoDownloadedIds: new Set(),
    sse: null,
    currentPreview: null,
    selectedImages: new Set(),
    searchQuery: "",
    searchSource: "YOUTUBE",
    searchPage: 1,
    searchHasMore: false,
    libraryKind: "ALL",
    libraryQuery: "",
    modalTargetUrl: null,
    serverlessMode: false,
    autoBrowserDownload: localStorage.getItem("da_auto_dl") !== "0",
    theme: document.documentElement.getAttribute("data-theme") || localStorage.getItem("da_theme") || "dark",
    abortControllers: new Map(),
  };

  const $ = (id) => document.getElementById(id);

  function iconSvg(name, size = "sm") {
    return `<svg class="ico ${size}"><use href="#ico-${name}"/></svg>`;
  }

  // ─── Utilities ───────────────────────────────────────────────────────────

  function toast(msg, type = "info") {
    const el = document.createElement("div");
    el.className = `toast ${type}`;
    el.textContent = msg;
    $("toastContainer").appendChild(el);
    setTimeout(() => el.remove(), 4000);
  }

  function escapeHtml(str) {
    return String(str || "")
      .replace(/&/g, "&amp;")
      .replace(/</g, "&lt;")
      .replace(/>/g, "&gt;")
      .replace(/"/g, "&quot;");
  }

  function formatBytes(bytes) {
    if (!bytes || bytes <= 0) return "0 B";
    const units = ["B", "KB", "MB", "GB", "TB"];
    const idx = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
    return `${(bytes / Math.pow(1024, idx)).toFixed(idx > 1 ? 1 : 0)} ${units[idx]}`;
  }

  function formatDate(ts) {
    if (!ts) return "";
    return new Date(ts * 1000).toLocaleString("vi-VN", {
      day: "2-digit",
      month: "2-digit",
      hour: "2-digit",
      minute: "2-digit",
    });
  }

  async function api(path, options = {}) {
    const resp = await fetch(path, {
      credentials: "same-origin",
      ...options,
    });
    if (resp.status === 401) {
      showAuthOverlay();
      throw new Error("Yêu cầu đăng nhập mật khẩu.");
    }
    const contentType = resp.headers.get("content-type") || "";
    const data = contentType.includes("application/json") ? await resp.json() : null;
    if (!resp.ok) {
      throw new Error((data && (data.detail || data.message)) || `Lỗi HTTP ${resp.status}`);
    }
    return data;
  }

  // ─── Theme & Preferences ─────────────────────────────────────────────────

  function applyTheme(theme) {
    const normalized = theme === "light" ? "light" : "dark";
    state.theme = normalized;
    document.documentElement.setAttribute("data-theme", normalized);
    localStorage.setItem("da_theme", normalized);

    const iconHref = normalized === "dark" ? "#ico-moon" : "#ico-sun";
    const desktopIco = $("desktopThemeIco");
    const mobileIco = $("mobileThemeIco");
    if (desktopIco) desktopIco.innerHTML = `<use href="${iconHref}"/>`;
    if (mobileIco) mobileIco.innerHTML = `<use href="${iconHref}"/>`;
    const labelEl = $("desktopThemeLabel");
    if (labelEl) labelEl.textContent = normalized === "dark" ? "Giao diện tối" : "Giao diện sáng";
    const darkCheck = $("settingsDarkModeCheck");
    if (darkCheck) darkCheck.checked = normalized === "dark";
    const metaTheme = $("metaThemeColor");
    if (metaTheme) metaTheme.setAttribute("content", normalized === "light" ? "#f4f7fb" : "#080c15");
  }

  // ─── Auth ────────────────────────────────────────────────────────────────

  function showAuthOverlay() {
    $("authOverlay").classList.remove("hidden");
    setTimeout(() => $("authPassword").focus(), 50);
  }

  function hideAuthOverlay() {
    $("authOverlay").classList.add("hidden");
    $("authError").classList.add("hidden");
  }

  async function checkAuthAndBoot() {
    applyTheme(state.theme);
    $("autoBrowserDownloadCheck").checked = state.autoBrowserDownload;
    try {
      const auth = await api("/api/auth/status");
      if (auth.auth_required && !auth.authenticated) {
        showAuthOverlay();
        return;
      }
      if (auth.auth_required) {
        $("logoutRow").classList.remove("hidden");
      }
      await bootWorkspace();
    } catch (err) {
      toast(err.message, "err");
    }
  }

  async function bootWorkspace() {
    hideAuthOverlay();
    setupBookmarklet();
    await loadEngineInfo();
    if (!state.serverlessMode) {
      connectSSE();
    }
    await loadLibrary();
    handleIncomingQueryParams();
  }

  function buildBookmarkletCode() {
    const appOrigin = window.location.origin;
    /* Zero-cookie, Trusted-Types-safe, single-line-safe bookmarklet for FB Reels 2025-2026 */
    const fn = function (origin) {
      try {
        var id = "__da_helper_panel__";
        var old = document.getElementById(id);
        if (old) old.remove();

        var pctChar = String.fromCharCode(37);
        var unesc = function (s) {
          return String(s || "")
            .replace(/\\u003C/gi, "<")
            .replace(/\\u003E/gi, ">")
            .replace(/\\\//g, "/")
            .replace(/\\u0026/g, "&")
            .replace(/\\u0025/g, pctChar)
            .replace(/&amp;/g, "&")
            .trim();
        };

        var found = [];
        var seen = new Set();
        var pushUrl = function (label, raw, score) {
          var u = unesc(raw);
          if (!u || u.indexOf("http") !== 0) return;
          if (u.indexOf(".jpg") !== -1 || u.indexOf(".png") !== -1 || u.indexOf(".webp") !== -1) return;
          if (seen.has(u)) return;
          seen.add(u);
          found.push({ label: label, url: u, score: score });
        };

        var currentId = (location.href.match(/(?:reel|reels|videos|v=)\/?(\d{6,})/) || [])[1] || "";

        var scanText = function (text, baseScore) {
          if (!text) return;
          var blocks = [text];
          if (currentId && text.indexOf(currentId) !== -1) {
            var idx = text.indexOf(currentId);
            blocks = [text.slice(Math.max(0, idx - 12000), idx + 35000), text];
          }
          var pats = [
            ["HD", /"progressive_url"\s*:\s*"(https?:[^"]+)"[^}]{0,200}"quality"\s*:\s*"HD"/g],
            ["HD", /"quality"\s*:\s*"HD"[^}]{0,200}"progressive_url"\s*:\s*"(https?:[^"]+)"/g],
            ["HD", /"browser_native_hd_url"\s*:\s*"(https?:[^"]+)"/g],
            ["HD", /"playable_url_quality_hd"\s*:\s*"(https?:[^"]+)"/g],
            ["HD", /"hd_src"\s*:\s*"(https?:[^"]+)"/g],
            ["MP4", /"progressive_url"\s*:\s*"(https?:[^"]+)"/g],
            ["SD", /"browser_native_sd_url"\s*:\s*"(https?:[^"]+)"/g],
            ["SD", /"playable_url"\s*:\s*"(https?:[^"]+)"/g],
            ["SD", /"sd_src"\s*:\s*"(https?:[^"]+)"/g]
          ];
          for (var bi = 0; bi < blocks.length; bi++) {
            var blk = blocks[bi];
            var bonus = bi === 0 && blocks.length > 1 ? 15 : 0;
            for (var pi = 0; pi < pats.length; pi++) {
              var lbl = pats[pi][0];
              var re = pats[pi][1];
              re.lastIndex = 0;
              var m;
              while ((m = re.exec(blk)) !== null) {
                pushUrl(lbl, m[1], baseScore + bonus + (lbl === "HD" ? 8 : lbl === "MP4" ? 5 : 2));
                if (found.length >= 24) break;
              }
            }
          }
        };

        var walkDeep = function (obj, depth, vis) {
          if (!obj || typeof obj !== "object" || depth > 5 || vis.has(obj)) return;
          vis.add(obj);
          var ks;
          try { ks = Object.keys(obj); } catch (e) { return; }
          for (var i = 0; i < ks.length && i < 60; i++) {
            var k = ks[i];
            if (k === "return" || k === "sibling" || k === "child" || k === "stateNode" || k === "_owner") continue;
            var v;
            try { v = obj[k]; } catch (e) { continue; }
            if (typeof v === "string" && v.indexOf("http") === 0) {
              if (k === "browser_native_hd_url" || k === "playable_url_quality_hd" || k === "hdSrc" || k === "hd_src") {
                pushUrl("HD", v, 30);
              } else if (k === "progressive_url") {
                var q = (obj.metadata && obj.metadata.quality) || "MP4";
                pushUrl(q, v, q === "HD" ? 32 : 26);
              } else if (k === "browser_native_sd_url" || k === "playable_url" || k === "sdSrc" || k === "sd_src") {
                pushUrl("SD", v, 22);
              } else if ((k === "src" || k === "url") && v.indexOf("fbcdn.net") !== -1 && (v.indexOf(".mp4") !== -1 || v.indexOf("/o1/v/t2/") !== -1)) {
                pushUrl("MP4", v, 18);
              }
            } else if (v && typeof v === "object") {
              walkDeep(v, depth + 1, vis);
            }
          }
        };

        var scanDom = function () {
          var scripts = document.scripts || [];
          var chunks = [];
          for (var si = 0; si < scripts.length; si++) {
            var txt = scripts[si].textContent || "";
            if (txt.indexOf("progressive_url") !== -1 || txt.indexOf("playable_url") !== -1 || txt.indexOf("browser_native_") !== -1 || txt.indexOf("hd_src") !== -1) {
              chunks.push(txt);
            }
          }
          scanText(chunks.join("\n"), 10);

          var vids = document.querySelectorAll("video");
          for (var vi = 0; vi < vids.length; vi++) {
            var vEl = vids[vi];
            var src = vEl.currentSrc || vEl.src || "";
            if (src.indexOf("http") === 0) pushUrl("Video", src, 14);
            var vKeys = Object.keys(vEl);
            for (var vk = 0; vk < vKeys.length; vk++) {
              if (vKeys[vk].indexOf("__reactFiber") === 0 || vKeys[vk].indexOf("__reactInternalInstance") === 0) {
                var cur = vEl[vKeys[vk]];
                var steps = 0;
                while (cur && steps < 24) {
                  if (cur.memoizedProps) walkDeep(cur.memoizedProps, 0, new Set());
                  cur = cur.return;
                  steps++;
                }
              }
            }
          }

          if (window.performance && performance.getEntriesByType) {
            var perf = performance.getEntriesByType("resource") || [];
            for (var ri = perf.length - 1; ri >= 0 && found.length < 24; ri--) {
              var rName = perf[ri].name || "";
              if (rName.indexOf("fbcdn.net") !== -1 && (rName.indexOf(".mp4") !== -1 || rName.indexOf("/o1/v/t2/") !== -1)) {
                var cleanR = rName.replace(/[&?](?:bytestart|byteend)=\d+/g, "");
                pushUrl("Stream", cleanR, 6);
              }
            }
          }
        };

        var cleanTitle = (document.title || "video").replace(/[<>:"/\\|?*\r\n]+/g, " ").trim().slice(0, 85) || "video";

        var box = document.createElement("div");
        box.id = id;
        box.style.cssText = "position:fixed;right:18px;bottom:18px;z-index:2147483647;width:350px;max-width:92vw;background:#0f172a;color:#f8fafc;border:1px solid #38bdf8;border-radius:16px;padding:14px;font-family:'Google Sans',system-ui,sans-serif;box-shadow:0 20px 50px rgba(0,0,0,.6);";

        var hdr = document.createElement("div");
        hdr.style.cssText = "display:flex;justify-content:space-between;align-items:center;margin-bottom:10px;";
        var titleStrong = document.createElement("strong");
        titleStrong.textContent = "Download All (An toàn • 0% Cookie)";
        titleStrong.style.cssText = "font-size:13.5px;color:#38bdf8;";
        var closeBtn = document.createElement("button");
        closeBtn.textContent = "✕";
        closeBtn.style.cssText = "background:#1e293b;color:#f8fafc;border:none;border-radius:8px;width:28px;height:28px;cursor:pointer;";
        closeBtn.onclick = function () { box.remove(); };
        hdr.appendChild(titleStrong);
        hdr.appendChild(closeBtn);
        box.appendChild(hdr);

        var statusEl = document.createElement("div");
        statusEl.style.cssText = "font-size:12px;color:#94a3b8;margin-bottom:10px;line-height:1.4;";
        statusEl.textContent = "Đang quét luồng video trên trang...";
        box.appendChild(statusEl);

        var list = document.createElement("div");
        list.style.cssText = "display:flex;flex-direction:column;gap:8px;max-height:260px;overflow:auto;";
        box.appendChild(list);
        document.body.appendChild(box);

        var renderResults = function () {
          while (list.firstChild) list.removeChild(list.firstChild);
          found.sort(function (a, b) { return b.score - a.score; });
          var top = found.slice(0, 6);
          statusEl.textContent = top.length
            ? "Tìm thấy " + top.length + " luồng video trực tiếp:"
            : "Không tìm thấy luồng MP4 trực tiếp. Hãy bấm F5 tải lại đúng link Reel này rồi bấm dấu trang lại.";

          top.forEach(function (item, i) {
            var row = document.createElement("div");
            row.style.cssText = "display:flex;gap:6px;align-items:center;";

            var dlBtn = document.createElement("button");
            dlBtn.textContent = "⬇ Lưu " + item.label + " #" + (i + 1);
            dlBtn.style.cssText = "flex:1;padding:8px 10px;border:none;border-radius:10px;background:linear-gradient(135deg,#06b6d4,#3b82f6);color:#fff;font-weight:700;font-size:12px;cursor:pointer;";
            dlBtn.onclick = function () {
              dlBtn.disabled = true;
              dlBtn.textContent = "Đang tải về máy...";
              fetch(item.url)
                .then(function (r) {
                  if (!r.ok) throw new Error("HTTP " + r.status);
                  return r.blob();
                })
                .then(function (blob) {
                  var bu = URL.createObjectURL(blob);
                  var a = document.createElement("a");
                  a.href = bu;
                  a.download = cleanTitle + "_" + item.label + ".mp4";
                  document.body.appendChild(a);
                  a.click();
                  a.remove();
                  setTimeout(function () { URL.revokeObjectURL(bu); }, 15000);
                  dlBtn.textContent = "Đã lưu về máy!";
                })
                .catch(function () {
                  window.open(origin + "/?media=" + encodeURIComponent(item.url) + "&title=" + encodeURIComponent(cleanTitle), "_blank");
                  dlBtn.textContent = "Đã chuyển sang Download All";
                })
                .finally(function () {
                  dlBtn.disabled = false;
                });
            };

            var openBtn = document.createElement("button");
            openBtn.textContent = "↗ Web";
            openBtn.style.cssText = "padding:8px 10px;border:1px solid #334155;border-radius:10px;background:#1e293b;color:#e2e8f0;font-size:12px;font-weight:600;cursor:pointer;";
            openBtn.onclick = function () {
              window.open(origin + "/?media=" + encodeURIComponent(item.url) + "&title=" + encodeURIComponent(cleanTitle), "_blank");
            };

            row.appendChild(dlBtn);
            row.appendChild(openBtn);
            list.appendChild(row);
          });

          if (!top.length) {
            var sendPageBtn = document.createElement("button");
            sendPageBtn.textContent = "↗ Gửi link trang sang Download All Web";
            sendPageBtn.style.cssText = "width:100%;padding:9px 12px;border:none;border-radius:10px;background:linear-gradient(135deg,#06b6d4,#3b82f6);color:#fff;font-weight:700;font-size:12px;cursor:pointer;";
            sendPageBtn.onclick = function () {
              window.open(origin + "/?url=" + encodeURIComponent(location.href), "_blank");
            };
            list.appendChild(sendPageBtn);
          }
        };

        scanDom();
        if (found.length) {
          renderResults();
        } else {
          statusEl.textContent = "Đang đọc dữ liệu Reel từ trình duyệt của bạn (không gửi ra ngoài)...";
          fetch(location.href, { credentials: "include" })
            .then(function (r) { return r.text(); })
            .then(function (html) {
              scanText(html, 25);
              renderResults();
            })
            .catch(function () {
              renderResults();
            });
        }
      } catch (err) {
        alert("Download All Helper: " + (err && err.message ? err.message : String(err)));
      }
    };
    const minified = fn.toString().replace(/\s*\n\s*/g, " ");
    return "javascript:" + encodeURIComponent("(" + minified + ")(" + JSON.stringify(appOrigin) + ");");
  }

  function setupBookmarklet() {
    const link = $("bookmarkletLink");
    if (!link) return;
    const code = buildBookmarkletCode();
    link.setAttribute("href", code);
    link.addEventListener("click", (e) => {
      e.preventDefault();
      toast("Hãy kéo nút này thả lên thanh dấu trang (Ctrl+Shift+B), đừng bấm trực tiếp ở đây!", "info");
    });
  }

  function handleIncomingQueryParams() {
    const params = new URLSearchParams(window.location.search);
    const mediaUrl = params.get("media");
    const pageUrl = params.get("url");
    const customTitle = params.get("title") || "";

    if (mediaUrl || pageUrl) {
      window.history.replaceState({}, "", window.location.pathname);
    }
    if (mediaUrl) {
      $("mainInput").value = mediaUrl;
      $("clearInputBtn").classList.remove("hidden");
      setInputMode("url");
      toast(customTitle ? `Đang tải: ${customTitle}` : "Đang tải video từ trình duyệt...", "info");
      enqueueDownload(mediaUrl);
    } else if (pageUrl) {
      $("mainInput").value = pageUrl;
      $("clearInputBtn").classList.remove("hidden");
      setInputMode("url");
      analyzeUrl(pageUrl);
    }
  }

  // ─── Navigation ──────────────────────────────────────────────────────────

  function switchTab(tab) {
    state.tab = tab;
    document.querySelectorAll(".nav-item").forEach((b) => {
      b.classList.toggle("active", b.dataset.tab === tab);
    });
    document.querySelectorAll(".tab-panel").forEach((p) => {
      p.classList.toggle("active", p.id === `tab-${tab}`);
    });
    if (tab === "library") loadLibrary();
    if (tab === "settings") loadEngineInfo();
  }

  // ─── Input Mode & Media Options ──────────────────────────────────────────

  function setInputMode(mode) {
    state.inputMode = mode;
    document.querySelectorAll("#inputModeSwitch .seg-btn").forEach((b) => {
      b.classList.toggle("active", b.dataset.mode === mode);
    });

    const input = $("mainInput");
    const analyzeBtn = $("analyzeBtn");
    const actionsWrap = analyzeBtn.parentElement;
    const primaryIco = $("primaryActionIco");
    const primaryText = $("primaryActionText");

    if (mode === "url") {
      input.placeholder = "Dán link YouTube, TikTok, Facebook, Instagram, X...";
      analyzeBtn.classList.remove("hidden");
      if (actionsWrap) actionsWrap.classList.remove("single-col");
      if (primaryIco) primaryIco.innerHTML = `<use href="#ico-download"/>`;
      if (primaryText) primaryText.textContent = "Tải ngay";
    } else if (mode === "search-yt") {
      input.placeholder = "Nhập từ khóa tìm kiếm trên YouTube...";
      analyzeBtn.classList.add("hidden");
      if (actionsWrap) actionsWrap.classList.add("single-col");
      if (primaryIco) primaryIco.innerHTML = `<use href="#ico-search"/>`;
      if (primaryText) primaryText.textContent = "Tìm YouTube";
    } else {
      input.placeholder = "Nhập từ khóa tìm kiếm trên TikTok...";
      analyzeBtn.classList.add("hidden");
      if (actionsWrap) actionsWrap.classList.add("single-col");
      if (primaryIco) primaryIco.innerHTML = `<use href="#ico-search"/>`;
      if (primaryText) primaryText.textContent = "Tìm TikTok";
    }
  }

  function setMediaType(type) {
    state.mediaType = type;
    document.querySelectorAll("#mediaTypeSwitch .seg-btn").forEach((b) => {
      b.classList.toggle("active", b.dataset.type === type);
    });
    $("videoQualityGroup").classList.toggle("hidden", type !== "VIDEO");
    $("audioFormatGroup").classList.toggle("hidden", type !== "AUDIO");
    $("hifiToggleWrap").classList.toggle("hidden", type !== "VIDEO");
  }

  // ─── Link Preview & Analysis ─────────────────────────────────────────────

  async function analyzeUrl(rawUrl) {
    const url = (rawUrl || $("mainInput").value).trim();
    if (!url) {
      toast("Vui lòng nhập liên kết cần phân tích.", "err");
      return;
    }
    const btn = $("analyzeBtn");
    btn.disabled = true;
    btn.innerHTML = `<span>Đang phân tích...</span>`;
    try {
      const meta = await api("/api/preview/meta", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ url, use_cookies: $("useCookiesCheck").checked }),
      });
      renderLinkPreview(meta);
    } catch (err) {
      toast(err.message, "err");
    } finally {
      btn.disabled = false;
      btn.innerHTML = `${iconSvg("search")}<span>Phân tích</span>`;
    }
  }

  function renderLinkPreview(meta) {
    state.currentPreview = meta;
    state.selectedImages = new Set(meta.images || []);

    $("linkPreviewCard").classList.remove("hidden");
    const thumbEl = $("previewThumb");
    const fallbackEl = $("previewThumbFallback");
    if (meta.thumbnail) {
      thumbEl.src = meta.thumbnail;
      thumbEl.classList.remove("hidden");
      if (fallbackEl) fallbackEl.classList.add("hidden");
      thumbEl.onerror = () => {
        thumbEl.classList.add("hidden");
        if (fallbackEl) fallbackEl.classList.remove("hidden");
      };
    } else {
      thumbEl.removeAttribute("src");
      thumbEl.classList.add("hidden");
      if (fallbackEl) fallbackEl.classList.remove("hidden");
    }
    $("previewPlatform").textContent = meta.platform || "Web";
    if (meta.duration_text) {
      $("previewDuration").textContent = meta.duration_text;
      $("previewDuration").classList.remove("hidden");
    } else {
      $("previewDuration").classList.add("hidden");
    }
    $("previewTitle").textContent = meta.title || meta.url;

    const parts = [];
    if (meta.uploader) parts.push(meta.uploader);
    if (meta.is_playlist) parts.push(`Danh sách phát (${meta.playlist_count} mục)`);
    if (meta.available_heights && meta.available_heights.length) {
      parts.push(`Tối đa ${meta.available_heights[0]}p`);
    }
    if (meta.images && meta.images.length) {
      parts.push(`${meta.images.length} ảnh`);
      setMediaType("IMAGE");
    }
    $("previewMeta").textContent = parts.join(" • ");

    const picker = $("previewImagePicker");
    if (meta.images && meta.images.length > 0) {
      picker.classList.remove("hidden");
      picker.innerHTML = meta.images
        .map(
          (img, idx) => `
          <div class="image-pick-item selected" data-img-url="${escapeHtml(img)}" title="Ảnh ${idx + 1}">
            <img src="${escapeHtml(img)}" alt="img-${idx + 1}" />
          </div>`
        )
        .join("");
      picker.querySelectorAll(".image-pick-item").forEach((el) => {
        el.addEventListener("click", () => {
          const u = el.dataset.imgUrl;
          if (state.selectedImages.has(u)) {
            state.selectedImages.delete(u);
            el.classList.remove("selected");
          } else {
            state.selectedImages.add(u);
            el.classList.add("selected");
          }
        });
      });
    } else {
      picker.classList.add("hidden");
      picker.innerHTML = "";
    }
  }

  // ─── Search (YouTube & TikTok + Load More) ───────────────────────────────

  async function runSearch(query, source, page = 1) {
    const q = query.trim();
    if (!q) {
      toast("Vui lòng nhập từ khóa tìm kiếm.", "err");
      return;
    }
    state.searchQuery = q;
    state.searchSource = source;
    state.searchPage = page;

    const grid = $("searchResultsGrid");
    const section = $("searchResultsSection");
    const loadMoreBtn = $("loadMoreSearchBtn");

    section.classList.remove("hidden");
    $("searchResultsTitle").textContent = `Kết quả ${source === "YOUTUBE" ? "YouTube" : "TikTok"}: "${q}"`;

    if (page === 1) {
      grid.innerHTML = `<div class="empty-state"><div class="spinner" style="margin:0 auto 10px"></div><p>Đang tìm kiếm...</p></div>`;
    } else {
      loadMoreBtn.disabled = true;
      loadMoreBtn.textContent = "Đang tải thêm...";
    }

    try {
      const res = await api("/api/search", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ query: q, source, page, limit: 15 }),
      });

      if (page === 1) grid.innerHTML = "";
      if (!res.items.length && page === 1) {
        grid.innerHTML = `<div class="empty-state" style="grid-column:1/-1"><p>Không tìm thấy kết quả phù hợp.</p></div>`;
      } else {
        res.items.forEach((item) => {
          const card = document.createElement("div");
          card.className = "search-card";
          card.innerHTML = `
            <div class="search-thumb">
              ${item.thumbnail_url ? `<img src="${escapeHtml(item.thumbnail_url)}" alt="" loading="lazy" />` : iconSvg("video", "xl")}
              ${item.duration_text ? `<span class="duration-badge">${escapeHtml(item.duration_text)}</span>` : ""}
            </div>
            <div class="search-body">
              <div class="search-title" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
              <div class="muted small-text">${escapeHtml(item.author)}</div>
              <div class="search-actions">
                <button type="button" class="btn btn-secondary small js-sr-preview">${iconSvg("play", "xs")}<span>Xem</span></button>
                <button type="button" class="btn btn-primary small js-sr-dl">${iconSvg("download", "xs")}<span>Tải</span></button>
              </div>
            </div>`;
          card.querySelector(".js-sr-preview").addEventListener("click", () => {
            openOnlinePreview(item.video_url, state.mediaType === "AUDIO");
          });
          card.querySelector(".js-sr-dl").addEventListener("click", () => {
            enqueueDownload(item.video_url);
          });
          grid.appendChild(card);
        });
      }

      state.searchHasMore = Boolean(res.has_more);
      loadMoreBtn.classList.toggle("hidden", !state.searchHasMore);
    } catch (err) {
      if (page === 1) {
        grid.innerHTML = `<div class="empty-state"><p>${escapeHtml(err.message)}</p></div>`;
      } else {
        toast(err.message, "err");
      }
    } finally {
      loadMoreBtn.disabled = false;
      loadMoreBtn.textContent = "Tải thêm kết quả";
    }
  }

  // ─── Downloads & SSE ─────────────────────────────────────────────────────

  async function enqueueDownload(customUrl = null) {
    const url = (customUrl || $("mainInput").value).trim();
    if (!url) {
      toast("Vui lòng dán liên kết cần tải.", "err");
      return;
    }

    const payload = {
      url,
      media_type: state.mediaType,
      video_quality: $("videoQualitySelect").value,
      audio_format: $("audioFormatSelect").value,
      hifi_audio: $("hifiAudioCheck").checked,
      download_playlist: $("playlistCheck").checked,
      use_aria2c: $("aria2cCheck").checked,
      use_cookies: $("useCookiesCheck").checked,
      selected_image_urls:
        state.mediaType === "IMAGE" && state.currentPreview && state.currentPreview.url === url
          ? Array.from(state.selectedImages)
          : [],
    };

    if (state.serverlessMode) {
      const tempId = `sv_${Date.now()}`;
      const controller = new AbortController();
      state.abortControllers.set(tempId, controller);

      upsertTask({
        task_id: tempId,
        url,
        platform: "Serverless",
        title: url,
        media_type: state.mediaType,
        quality_label: "Đang phân tích",
        status: "RUNNING",
        progress: 5,
        status_line: "Đang kết nối & lấy luồng tải...",
        files: [],
        created_at: Date.now() / 1000,
      });

      try {
        const res = await api("/api/downloads/direct", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload),
          signal: controller.signal,
        });

        const baseTask = {
          task_id: tempId,
          url,
          platform: res.platform,
          title: res.title,
          media_type: state.mediaType,
          quality_label: (res.items[0] && res.items[0].quality) || "Trực tiếp",
          status: "RUNNING",
          progress: 8,
          status_line: "Đang tải tệp về máy...",
          files: [],
          saved_blobs: [],
          created_at: Date.now() / 1000,
        };
        upsertTask(baseTask);

        const savedBlobs = [];
        let usedProxy = false;
        for (let idx = 0; idx < res.items.length; idx++) {
          const item = res.items[idx];
          const blobInfo = await downloadSmartToBlob(
            tempId,
            baseTask,
            item,
            idx,
            res.items.length,
            controller.signal
          );
          if (blobInfo.via === "proxy") usedProxy = true;
          savedBlobs.push(blobInfo);
          if (state.autoBrowserDownload) {
            saveBlobToDisk(blobInfo.blobUrl, blobInfo.filename);
          }
        }

        const routeNote = usedProxy ? "Qua proxy Vercel" : "Trực tiếp CDN • 0 MB Vercel";
        const totalSavedBytes = savedBlobs.reduce((acc, b) => acc + (b.sizeBytes || 0), 0);
        addLocalHistoryEntry({
          id: `h_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
          title: res.title || url,
          url,
          platform: res.platform || "Web",
          kind: state.mediaType,
          quality: (res.items[0] && res.items[0].quality) || "",
          size_bytes: totalSavedBytes,
          thumbnail: res.thumbnail || "",
          created_at: Date.now() / 1000,
        });
        loadLibrary();

        upsertTask({
          ...baseTask,
          status: "COMPLETED",
          progress: 100,
          speed: "",
          eta: "",
          status_line: state.autoBrowserDownload
            ? `Đã tải xong & lưu về máy (${savedBlobs.length} tệp • ${routeNote})`
            : `Đã sẵn sàng lưu (${savedBlobs.length} tệp • ${routeNote})`,
          saved_blobs: savedBlobs,
          direct_items: res.items,
          silentToast: true,
        });
        toast(
          state.autoBrowserDownload ? `Đã lưu về máy: ${res.title}` : `Đã tải xong: ${res.title}`,
          "ok"
        );
      } catch (err) {
        const isAbort = err && err.name === "AbortError";
        upsertTask({
          task_id: tempId,
          url,
          platform: "Serverless",
          title: url,
          media_type: state.mediaType,
          quality_label: isAbort ? "Đã hủy" : "Lỗi",
          status: isAbort ? "CANCELLED" : "FAILED",
          progress: 0,
          speed: "",
          eta: "",
          error: isAbort ? null : err.message,
          status_line: isAbort ? "Đã hủy tải xuống" : "Tải thất bại",
          files: [],
          created_at: Date.now() / 1000,
        });
        if (!isAbort) toast(err.message, "err");
      } finally {
        state.abortControllers.delete(tempId);
      }
      return;
    }

    try {
      const task = await api("/api/downloads", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(payload),
      });
      upsertTask(task);
      toast("Đã thêm vào hàng đợi tải xuống!", "ok");
    } catch (err) {
      toast(err.message, "err");
    }
  }

  function connectSSE() {
    if (state.sse) {
      state.sse.close();
      state.sse = null;
    }
    const es = new EventSource("/api/downloads/events", { withCredentials: true });
    state.sse = es;

    es.addEventListener("snapshot", (ev) => {
      try {
        const list = JSON.parse(ev.data);
        state.tasks.clear();
        list.forEach((t) => state.tasks.set(t.task_id, t));
        renderTasks();
      } catch (_) {}
    });

    es.addEventListener("task", (ev) => {
      try {
        const task = JSON.parse(ev.data);
        upsertTask(task);
      } catch (_) {}
    });

    es.onerror = () => {
      // Browser EventSource auto-reconnects; refresh list once on fallback
    };
  }

  function upsertTask(task) {
    const prev = state.tasks.get(task.task_id);
    state.tasks.set(task.task_id, task);
    renderTasks();

    if (
      task.status === "COMPLETED" &&
      (!prev || prev.status !== "COMPLETED")
    ) {
      if (!task.silentToast) {
        toast(`Đã tải xong: ${task.title}`, "ok");
      }
      loadLibrary();
      if (state.autoBrowserDownload && task.files && task.files.length && !state.autoDownloadedIds.has(task.task_id)) {
        state.autoDownloadedIds.add(task.task_id);
        triggerBrowserDownload(task.files[0].id);
      }
    }
  }

  function saveBlobToDisk(blobUrl, filename) {
    const a = document.createElement("a");
    a.href = blobUrl;
    a.download = filename || "download";
    document.body.appendChild(a);
    a.click();
    a.remove();
  }

  async function downloadSmartToBlob(taskId, baseTask, item, itemIndex, totalItems, signal) {
    // Tier 1: Try direct browser fetch from CDN (0 MB Vercel bandwidth!)
    if (item.url && item.url.startsWith("http")) {
      try {
        const resp = await fetch(item.url, {
          mode: "cors",
          credentials: "omit",
          signal,
        });
        if (resp.ok && resp.body) {
          const totalSize = Number(resp.headers.get("content-length") || "0");
          const mimeType = resp.headers.get("content-type") || "application/octet-stream";
          const reader = resp.body.getReader();
          const parts = [];
          let loaded = 0;
          const startTs = performance.now();
          let lastUiTs = 0;
          const fileTag = totalItems > 1 ? ` (${itemIndex + 1}/${totalItems})` : "";

          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            if (value && value.byteLength > 0) {
              parts.push(value);
              loaded += value.byteLength;
              const now = performance.now();
              if (now - lastUiTs > 180) {
                lastUiTs = now;
                const elapsedSec = Math.max(0.1, (now - startTs) / 1000);
                const speedBps = loaded / elapsedSec;
                const pct =
                  totalSize > 0
                    ? Math.min(99, (loaded / totalSize) * 100)
                    : Math.min(95, 15 + parts.length * 2);
                const etaSec =
                  totalSize > 0 && speedBps > 0 ? Math.max(0, (totalSize - loaded) / speedBps) : 0;

                upsertTask({
                  ...baseTask,
                  status: "RUNNING",
                  progress: Number(pct.toFixed(1)),
                  speed: `${formatBytes(speedBps)}/s`,
                  eta: etaSec > 0 ? `${Math.ceil(etaSec)}s` : "",
                  status_line:
                    totalSize > 0
                      ? `Trực tiếp CDN${fileTag}: ${formatBytes(loaded)} / ${formatBytes(totalSize)} (${pct.toFixed(0)}%)`
                      : `Trực tiếp CDN${fileTag}: ${formatBytes(loaded)}...`,
                });
              }
            }
          }

          if (loaded > 0) {
            const blob = new Blob(parts, { type: mimeType });
            const blobUrl = URL.createObjectURL(blob);
            return {
              blobUrl,
              filename: item.filename || "download",
              sizeBytes: blob.size,
              quality: item.quality || item.ext || "",
              via: "direct",
            };
          }
        }
      } catch (err) {
        if (err && err.name === "AbortError") throw err;
        // CDN blocked CORS or direct fetch failed -> seamlessly fall back to chunked proxy
      }
    }

    // Tier 2: Fallback via 3 MB chunked proxy on Vercel
    return downloadChunkedToBlob(taskId, baseTask, item, itemIndex, totalItems, signal);
  }

  async function downloadChunkedToBlob(taskId, baseTask, item, itemIndex, totalItems, signal) {
    const CHUNK_SIZE = 3_000_000; // 3 MB per request (safe under Vercel 4.5 MB limit)
    const parts = [];
    let offset = 0;
    let totalSize = 0;
    let mimeType = "application/octet-stream";
    const startTs = performance.now();

    while (true) {
      const qs = new URLSearchParams({
        token: item.download_token,
        start: String(offset),
        size: String(CHUNK_SIZE),
      });

      let resp = null;
      let lastErr = null;
      for (let attempt = 0; attempt < 3; attempt++) {
        try {
          resp = await fetch(`/api/downloads/chunk?${qs.toString()}`, {
            credentials: "same-origin",
            signal,
          });
          if (resp.ok) {
            lastErr = null;
            break;
          }
          let msg = `Lỗi tải dữ liệu (${resp.status})`;
          try {
            const j = await resp.json();
            if (j && j.detail) msg = j.detail;
          } catch (_) {}
          lastErr = new Error(msg);
          // Do not retry auth/expired-token errors
          if (resp.status === 400 || resp.status === 401 || resp.status === 403) {
            throw lastErr;
          }
        } catch (err) {
          if (err && err.name === "AbortError") throw err;
          if (lastErr && resp && (resp.status === 400 || resp.status === 401 || resp.status === 403)) {
            throw lastErr;
          }
          lastErr = err;
        }
        if (attempt < 2) {
          await new Promise((r) => setTimeout(r, 600 * (attempt + 1)));
        }
      }
      if (lastErr || !resp || !resp.ok) {
        throw lastErr || new Error("Lỗi tải dữ liệu từ proxy.");
      }

      const buf = await resp.arrayBuffer();
      if (buf.byteLength > 0) {
        parts.push(buf);
        offset += buf.byteLength;
      }

      const hdrTotal = Number(resp.headers.get("X-Total-Size") || "0");
      if (hdrTotal > 0) totalSize = hdrTotal;
      const ctype = resp.headers.get("Content-Type");
      if (ctype) mimeType = ctype;

      const elapsedSec = Math.max(0.1, (performance.now() - startTs) / 1000);
      const speedBps = offset / elapsedSec;
      const pct = totalSize > 0 ? Math.min(99, (offset / totalSize) * 100) : Math.min(95, 15 + parts.length * 10);
      const etaSec = totalSize > 0 && speedBps > 0 ? Math.max(0, (totalSize - offset) / speedBps) : 0;

      const fileTag = totalItems > 1 ? ` (${itemIndex + 1}/${totalItems})` : "";
      upsertTask({
        ...baseTask,
        status: "RUNNING",
        progress: Number(pct.toFixed(1)),
        speed: `${formatBytes(speedBps)}/s`,
        eta: etaSec > 0 ? `${Math.ceil(etaSec)}s` : "",
        status_line:
          totalSize > 0
            ? `Qua proxy${fileTag}: ${formatBytes(offset)} / ${formatBytes(totalSize)} (${pct.toFixed(0)}%)`
            : `Qua proxy${fileTag}: ${formatBytes(offset)}...`,
      });

      const isComplete = resp.headers.get("X-Complete") === "1" || buf.byteLength === 0;
      if (isComplete) break;
    }

    const blob = new Blob(parts, { type: mimeType });
    const blobUrl = URL.createObjectURL(blob);
    return {
      blobUrl,
      filename: item.filename || "download",
      sizeBytes: blob.size,
      quality: item.quality || item.ext || "",
      via: "proxy",
    };
  }

  function triggerBrowserDownload(fileId) {
    const a = document.createElement("a");
    a.href = `/api/library/${encodeURIComponent(fileId)}/download`;
    a.download = "";
    document.body.appendChild(a);
    a.click();
    a.remove();
  }

  function renderTasks() {
    const list = Array.from(state.tasks.values()).sort((a, b) => b.created_at - a.created_at);
    const activeCount = list.filter((t) => ["QUEUED", "RUNNING", "PROCESSING"].includes(t.status)).length;
    const badge = $("activeTaskBadge");
    badge.textContent = String(activeCount);
    badge.classList.toggle("hidden", activeCount === 0);

    const container = $("tasksContainer");
    if (!list.length) {
      container.innerHTML = `
        <div class="empty-state">
          <div class="empty-icon">${iconSvg("inbox", "xl")}</div>
          <p>Chưa có tác vụ tải nào. Dán liên kết ở trên để bắt đầu!</p>
        </div>`;
      return;
    }

    container.innerHTML = list
      .map((t) => {
        const isRunning = ["QUEUED", "RUNNING", "PROCESSING"].includes(t.status);
        const pillClass =
          t.status === "COMPLETED" ? "ok" : t.status === "FAILED" ? "err" : isRunning ? "run" : "";
        const statusLabel = {
          QUEUED: "Chờ tải",
          RUNNING: "Đang tải",
          PROCESSING: "Đang xử lý",
          COMPLETED: "Hoàn tất",
          FAILED: "Thất bại",
          CANCELLED: "Đã hủy",
        }[t.status] || t.status;

        const blobButtons = (t.saved_blobs || [])
          .map(
            (b, i) => `
            <a class="btn btn-primary small" href="${escapeHtml(b.blobUrl)}" download="${escapeHtml(b.filename)}">
              ${iconSvg("download")}<span>Lưu lại vào máy (${formatBytes(b.sizeBytes)}${t.saved_blobs.length > 1 ? ` #${i + 1}` : ""})</span>
            </a>`
          )
          .join("");

        const directButtons =
          blobButtons ||
          (t.direct_items || [])
            .map(
              (d) => `
            <a class="btn btn-primary small" href="${escapeHtml(d.url)}" target="_blank" rel="noopener noreferrer" download="${escapeHtml(d.filename)}">
              ${iconSvg("download")}<span>Tải về máy (${escapeHtml(d.quality || d.ext.toUpperCase())})</span>
            </a>`
            )
            .join("");

        const fileButtons =
          directButtons +
          (t.files || [])
            .map(
              (f) => `
            <a class="btn btn-primary small" href="/api/library/${encodeURIComponent(f.id)}/download" download>
              ${iconSvg("download")}<span>Tải về máy (${formatBytes(f.size_bytes)})</span>
            </a>
            <button type="button" class="btn btn-secondary small js-play-file" data-fid="${escapeHtml(f.id)}" data-kind="${escapeHtml(f.kind)}" data-name="${escapeHtml(f.name)}">
              ${iconSvg("play", "xs")}<span>Phát ngay</span>
            </button>`
            )
            .join("");

        const isPrivateErr =
          t.status === "FAILED" &&
          /riêng tư|đăng nhập|logged-in|no video found/i.test(t.error || "");

        return `
          <div class="task-card">
            <div class="task-top">
              <div style="min-width:0">
                <div class="task-title">${escapeHtml(t.title || t.url)}</div>
                <div class="task-meta">
                  <span class="pill ${pillClass}">${statusLabel}</span>
                  <span>${escapeHtml(t.platform)}</span>
                  <span>• ${escapeHtml(t.quality_label)}</span>
                  ${t.speed ? `<span>• ${escapeHtml(t.speed)}</span>` : ""}
                  ${t.eta ? `<span>• còn ${escapeHtml(t.eta)}</span>` : ""}
                </div>
              </div>
              <div>
                ${
                  isRunning
                    ? `<button type="button" class="btn btn-danger small js-cancel-task" data-tid="${escapeHtml(t.task_id)}">${iconSvg("close", "xs")}<span>Hủy</span></button>`
                    : ""
                }
              </div>
            </div>
            <div class="progress-track">
              <div class="progress-fill" style="width:${Math.max(0, Math.min(100, t.progress || 0))}%"></div>
            </div>
            <div class="muted small-text">${escapeHtml(t.error || t.status_line)}</div>
            ${
              isPrivateErr
                ? `<div class="task-files"><button type="button" class="btn btn-secondary small js-open-safe-helper">${iconSvg("shield")}<span>Dùng công cụ tải an toàn (không dùng Cookie)</span></button></div>`
                : ""
            }
            ${fileButtons ? `<div class="task-files">${fileButtons}</div>` : ""}
          </div>`;
      })
      .join("");

    container.querySelectorAll(".js-cancel-task").forEach((btn) => {
      btn.addEventListener("click", async () => {
        const tid = btn.dataset.tid;
        if (state.abortControllers.has(tid)) {
          state.abortControllers.get(tid).abort();
          return;
        }
        try {
          await api(`/api/downloads/${encodeURIComponent(tid)}/cancel`, { method: "POST" });
          toast("Đã yêu cầu hủy tác vụ.", "info");
        } catch (err) {
          toast(err.message, "err");
        }
      });
    });

    container.querySelectorAll(".js-play-file").forEach((btn) => {
      btn.addEventListener("click", () => {
        playLibraryFile(btn.dataset.fid, btn.dataset.kind, btn.dataset.name);
      });
    });

    container.querySelectorAll(".js-open-safe-helper").forEach((btn) => {
      btn.addEventListener("click", () => {
        switchTab("settings");
        const card = $("safeHelperCard");
        if (card) card.scrollIntoView({ behavior: "smooth", block: "center" });
      });
    });
  }

  // ─── Online Preview & Media Modal ────────────────────────────────────────

  function setMediaSpeed(rate) {
    $("modalVideo").playbackRate = rate;
    $("modalAudio").playbackRate = rate;
    document.querySelectorAll("#speedPicker .speed-btn").forEach((b) => {
      b.classList.toggle("active", Number(b.dataset.rate) === rate);
    });
  }

  function resetModalMedia() {
    const v = $("modalVideo");
    const a = $("modalAudio");
    const img = $("modalImage");
    v.pause();
    v.removeAttribute("src");
    v.load();
    v.classList.add("hidden");
    a.pause();
    a.removeAttribute("src");
    a.load();
    a.classList.add("hidden");
    img.removeAttribute("src");
    img.classList.add("hidden");
    $("speedPicker").classList.add("hidden");
    $("modalDownloadLink").classList.add("hidden");
    $("modalQueueDownloadBtn").classList.add("hidden");
  }

  function closeMediaModal() {
    resetModalMedia();
    $("mediaModal").classList.add("hidden");
  }

  async function openOnlinePreview(url, preferAudio = false) {
    state.modalTargetUrl = url;
    resetModalMedia();
    $("mediaModal").classList.remove("hidden");
    $("modalBadge").textContent = preferAudio ? "Nghe thử online" : "Xem trước online";
    $("modalTitle").textContent = "Đang lấy luồng phát...";
    $("modalLoading").classList.remove("hidden");
    $("modalQueueDownloadBtn").classList.remove("hidden");

    try {
      const res = await api("/api/preview/stream", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          url,
          prefer_audio: preferAudio,
          use_cookies: $("useCookiesCheck").checked,
        }),
      });
      $("modalLoading").classList.add("hidden");
      $("modalTitle").textContent = res.title || url;
      $("modalBadge").textContent = res.platform || "Preview";
      $("speedPicker").classList.remove("hidden");
      setMediaSpeed(1);

      if (res.is_audio_only) {
        const a = $("modalAudio");
        a.src = res.proxy_url;
        a.classList.remove("hidden");
        a.play().catch(() => {});
      } else {
        const v = $("modalVideo");
        v.src = res.proxy_url;
        v.classList.remove("hidden");
        v.play().catch(() => {});
      }
    } catch (err) {
      $("modalLoading").classList.add("hidden");
      closeMediaModal();
      toast(err.message, "err");
    }
  }

  function playLibraryFile(fileId, kind, name) {
    const streamUrl = `/api/library/${encodeURIComponent(fileId)}/stream`;
    const downloadUrl = `/api/library/${encodeURIComponent(fileId)}/download`;

    if (kind === "AUDIO") {
      // Persistent bottom Music Player
      const player = $("globalAudioPlayer");
      $("musicBarTitle").textContent = name;
      $("musicBar").classList.remove("hidden");
      player.src = streamUrl;
      player.play().catch(() => {});
      return;
    }

    resetModalMedia();
    $("mediaModal").classList.remove("hidden");
    $("modalLoading").classList.add("hidden");
    $("modalBadge").textContent = kind === "VIDEO" ? "Video" : "Ảnh";
    $("modalTitle").textContent = name;
    $("modalDownloadLink").href = downloadUrl;
    $("modalDownloadLink").classList.remove("hidden");

    if (kind === "VIDEO") {
      const v = $("modalVideo");
      v.src = streamUrl;
      v.classList.remove("hidden");
      $("speedPicker").classList.remove("hidden");
      setMediaSpeed(1);
      v.play().catch(() => {});
    } else {
      const img = $("modalImage");
      img.src = streamUrl;
      img.classList.remove("hidden");
    }
  }

  // ─── Library & Local Download History (Vercel) ───────────────────────────

  const HISTORY_STORAGE_KEY = "da_download_history";

  function getLocalHistory() {
    try {
      const raw = localStorage.getItem(HISTORY_STORAGE_KEY);
      const parsed = raw ? JSON.parse(raw) : [];
      return Array.isArray(parsed) ? parsed : [];
    } catch (_) {
      return [];
    }
  }

  function saveLocalHistory(items) {
    try {
      localStorage.setItem(HISTORY_STORAGE_KEY, JSON.stringify(items.slice(0, 200)));
    } catch (_) {}
  }

  function addLocalHistoryEntry(entry) {
    const items = getLocalHistory();
    items.unshift(entry);
    saveLocalHistory(items);
  }

  function deleteLocalHistoryEntry(id) {
    const items = getLocalHistory().filter((x) => x.id !== id);
    saveLocalHistory(items);
    loadLibrary();
  }

  function renderLocalHistory() {
    const allItems = getLocalHistory();
    let vCount = 0;
    let aCount = 0;
    let iCount = 0;
    let totalBytes = 0;
    allItems.forEach((x) => {
      totalBytes += x.size_bytes || 0;
      if (x.kind === "VIDEO") vCount++;
      else if (x.kind === "AUDIO") aCount++;
      else if (x.kind === "IMAGE") iCount++;
    });

    $("libraryNavLabel").textContent = "Lịch sử";
    const navIco = $("libraryNavIco");
    if (navIco) navIco.innerHTML = `<use href="#ico-history"/>`;
    $("libraryPageTitle").textContent = "Lịch sử đã tải";
    $("refreshLibraryBtn").classList.add("hidden");
    $("clearAllHistoryBtn").classList.toggle("hidden", allItems.length === 0);
    $("libraryCountBadge").textContent = String(allItems.length);
    $("libraryStatsText").textContent =
      `${vCount} Video • ${aCount} Nhạc • ${iCount} Ảnh • Tổng đã tải: ${formatBytes(totalBytes)} (lưu cục bộ trên trình duyệt)`;

    const q = state.libraryQuery.trim().toLowerCase();
    const filtered = allItems.filter((item) => {
      if (state.libraryKind !== "ALL" && item.kind !== state.libraryKind) return false;
      if (q && !(item.title || "").toLowerCase().includes(q) && !(item.platform || "").toLowerCase().includes(q)) {
        return false;
      }
      return true;
    });

    const grid = $("libraryGrid");
    if (!filtered.length) {
      grid.innerHTML = `
        <div class="empty-state" style="grid-column:1/-1">
          <div class="empty-icon">${iconSvg("history", "xl")}</div>
          <p>${allItems.length ? "Không có mục lịch sử nào khớp bộ lọc." : "Chưa có lịch sử tải xuống. Tệp bạn tải sẽ được ghi lại tại đây."}</p>
        </div>`;
      return;
    }

    grid.innerHTML = filtered
      .map((item) => {
        const fallbackIco = item.kind === "VIDEO" ? "video" : item.kind === "AUDIO" ? "music" : "image";
        const iconHtml = item.thumbnail
          ? `<img src="${escapeHtml(item.thumbnail)}" alt="" loading="lazy" />`
          : iconSvg(fallbackIco, "lg");
        const metaParts = [
          escapeHtml(item.platform || "Web"),
          item.quality ? escapeHtml(item.quality) : "",
          item.size_bytes ? formatBytes(item.size_bytes) : "",
          formatDate(item.created_at),
        ].filter(Boolean);

        return `
          <div class="lib-card">
            <div class="lib-head">
              <div class="lib-icon">${iconHtml}</div>
              <div style="min-width:0">
                <div class="lib-name" title="${escapeHtml(item.title)}">${escapeHtml(item.title)}</div>
                <div class="muted small-text">${metaParts.join(" • ")}</div>
              </div>
            </div>
            <div class="lib-actions">
              <button type="button" class="btn btn-secondary small js-hist-preview" data-url="${escapeHtml(item.url)}" data-kind="${escapeHtml(item.kind)}">${iconSvg("play", "xs")}<span>Xem</span></button>
              <button type="button" class="btn btn-primary small js-hist-redl" data-url="${escapeHtml(item.url)}" data-kind="${escapeHtml(item.kind)}">${iconSvg("download", "xs")}<span>Tải lại</span></button>
              <button type="button" class="btn btn-danger small btn-icon-only js-hist-del" data-hid="${escapeHtml(item.id)}" aria-label="Xóa khỏi lịch sử" title="Xóa khỏi lịch sử">${iconSvg("trash", "sm")}</button>
            </div>
          </div>`;
      })
      .join("");

    grid.querySelectorAll(".js-hist-preview").forEach((btn) => {
      btn.addEventListener("click", () => {
        openOnlinePreview(btn.dataset.url, btn.dataset.kind === "AUDIO");
      });
    });

    grid.querySelectorAll(".js-hist-redl").forEach((btn) => {
      btn.addEventListener("click", () => {
        if (btn.dataset.kind) setMediaType(btn.dataset.kind);
        switchTab("home");
        enqueueDownload(btn.dataset.url);
      });
    });

    grid.querySelectorAll(".js-hist-del").forEach((btn) => {
      btn.addEventListener("click", () => {
        deleteLocalHistoryEntry(btn.dataset.hid);
        toast("Đã xóa khỏi lịch sử.", "ok");
      });
    });
  }

  async function loadLibrary() {
    if (state.serverlessMode) {
      renderLocalHistory();
      return;
    }
    try {
      const params = new URLSearchParams({
        kind: state.libraryKind,
        q: state.libraryQuery,
      });
      const data = await api(`/api/library?${params.toString()}`);
      const stats = data.stats || {};
      const totalFiles = (stats.video_count || 0) + (stats.audio_count || 0) + (stats.image_count || 0);
      $("libraryCountBadge").textContent = String(totalFiles);
      $("libraryStatsText").textContent =
        `${stats.video_count || 0} Video • ${stats.audio_count || 0} Nhạc • ${stats.image_count || 0} Ảnh • Tổng dung lượng: ${formatBytes(stats.total_bytes || 0)}`;

      const grid = $("libraryGrid");
      if (!data.items.length) {
        grid.innerHTML = `
          <div class="empty-state" style="grid-column:1/-1">
            <div class="empty-icon">${iconSvg("library", "xl")}</div>
            <p>Thư viện trống hoặc không có tệp khớp bộ lọc.</p>
          </div>`;
        return;
      }

      grid.innerHTML = data.items
        .map((item) => {
          const iconHtml =
            item.kind === "IMAGE"
              ? `<img src="/api/library/${encodeURIComponent(item.id)}/stream" alt="" loading="lazy" />`
              : iconSvg(item.kind === "VIDEO" ? "video" : "music", "lg");
          return `
            <div class="lib-card">
              <div class="lib-head">
                <div class="lib-icon">${iconHtml}</div>
                <div style="min-width:0">
                  <div class="lib-name" title="${escapeHtml(item.name)}">${escapeHtml(item.name)}</div>
                  <div class="muted small-text">${formatBytes(item.size_bytes)} • ${formatDate(item.modified_ts)}</div>
                </div>
              </div>
              <div class="lib-actions">
                <button type="button" class="btn btn-secondary small js-lib-play" data-fid="${escapeHtml(item.id)}" data-kind="${escapeHtml(item.kind)}" data-name="${escapeHtml(item.name)}">
                  ${iconSvg("play", "xs")}<span>${item.kind === "IMAGE" ? "Xem" : "Phát"}</span>
                </button>
                <a class="btn btn-primary small" href="/api/library/${encodeURIComponent(item.id)}/download" download>${iconSvg("download", "xs")}<span>Tải</span></a>
                <button type="button" class="btn btn-danger small btn-icon-only js-lib-del" data-fid="${escapeHtml(item.id)}" aria-label="Xóa tệp">${iconSvg("trash", "sm")}</button>
              </div>
            </div>`;
        })
        .join("");

      grid.querySelectorAll(".js-lib-play").forEach((btn) => {
        btn.addEventListener("click", () => {
          playLibraryFile(btn.dataset.fid, btn.dataset.kind, btn.dataset.name);
        });
      });

      grid.querySelectorAll(".js-lib-del").forEach((btn) => {
        btn.addEventListener("click", async () => {
          if (!confirm("Bạn có chắc muốn xóa tệp này khỏi máy chủ?")) return;
          try {
            await api(`/api/library/${encodeURIComponent(btn.dataset.fid)}`, { method: "DELETE" });
            toast("Đã xóa tệp.", "ok");
            loadLibrary();
          } catch (err) {
            toast(err.message, "err");
          }
        });
      });
    } catch (err) {
      toast(err.message, "err");
    }
  }

  // ─── Settings & Cookies ──────────────────────────────────────────────────

  async function loadEngineInfo() {
    try {
      const info = await api("/api/info");
      state.serverlessMode = Boolean(info.serverless_mode);
      $("appVersionBadge").textContent = state.serverlessMode
        ? "Vercel"
        : `v${info.app_version.split("-")[0]}`;
      $("setAppVer").textContent = info.app_version + (state.serverlessMode ? " (Serverless)" : "");
      $("setYtdlpVer").textContent = info.yt_dlp_version;
      $("setFfmpeg").textContent = info.ffmpeg_available ? "Sẵn sàng" : "Không khả dụng (Serverless)";
      $("setAria2c").textContent = info.aria2c_available ? "Sẵn sàng" : "Không khả dụng (Serverless)";
      $("setMaxConc").textContent = state.serverlessMode ? "Tải trực tiếp CDN" : `${info.max_concurrent} luồng`;

      // Hide Docker/server-only controls when running on Vercel Serverless
      $("serverOnlyToggles").classList.toggle("hidden", state.serverlessMode);
      $("updateYtdlpWrap").classList.toggle("hidden", state.serverlessMode);
      $("cookieManagerCard").classList.toggle("hidden", state.serverlessMode);

      $("sidebarEngineStatus").innerHTML = state.serverlessMode
        ? `<span class="dot dot-ok"></span><span>Vercel Serverless</span>`
        : info.ffmpeg_available
        ? `<span class="dot dot-ok"></span><span>yt-dlp ${escapeHtml(info.yt_dlp_version)}</span>`
        : `<span class="dot dot-warn"></span><span>Thiếu FFmpeg</span>`;

      const pill = $("cookieStatusPill");
      if (info.has_cookies) {
        pill.textContent = `Đã lưu (${formatBytes(info.cookies_size_bytes)})`;
        pill.className = "pill ok";
      } else {
        pill.textContent = "Chưa có cookie";
        pill.className = "pill";
      }
    } catch (_) {}
  }

  // ─── Event Bindings ──────────────────────────────────────────────────────

  function bindEvents() {
    // Auth form
    $("authForm").addEventListener("submit", async (e) => {
      e.preventDefault();
      try {
        await api("/api/auth/login", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ password: $("authPassword").value }),
        });
        $("authPassword").value = "";
        $("logoutRow").classList.remove("hidden");
        await bootWorkspace();
      } catch (err) {
        $("authError").textContent = err.message;
        $("authError").classList.remove("hidden");
      }
    });

    $("logoutBtn").addEventListener("click", async () => {
      await api("/api/auth/logout", { method: "POST" });
      if (state.sse) state.sse.close();
      showAuthOverlay();
    });

    // Sidebar nav
    document.querySelectorAll(".nav-item").forEach((btn) => {
      btn.addEventListener("click", () => switchTab(btn.dataset.tab));
    });

    // Theme toggles (Desktop sidebar, Mobile top bar, Settings switch)
    const toggleTheme = () => applyTheme(state.theme === "dark" ? "light" : "dark");
    $("themeToggleBtn").addEventListener("click", toggleTheme);
    if ($("mobileThemeBtn")) $("mobileThemeBtn").addEventListener("click", toggleTheme);
    $("settingsDarkModeCheck").addEventListener("change", (e) => {
      applyTheme(e.target.checked ? "dark" : "light");
    });
    $("autoBrowserDownloadCheck").addEventListener("change", (e) => {
      state.autoBrowserDownload = e.target.checked;
      localStorage.setItem("da_auto_dl", e.target.checked ? "1" : "0");
    });

    // Input mode & media type
    document.querySelectorAll("#inputModeSwitch .seg-btn").forEach((b) => {
      b.addEventListener("click", () => setInputMode(b.dataset.mode));
    });
    document.querySelectorAll("#mediaTypeSwitch .seg-btn").forEach((b) => {
      b.addEventListener("click", () => setMediaType(b.dataset.type));
    });

    // Clipboard paste & clear
    $("pasteBtn").addEventListener("click", async () => {
      try {
        const text = await navigator.clipboard.readText();
        if (text) {
          $("mainInput").value = text.trim();
          $("clearInputBtn").classList.remove("hidden");
          if (state.inputMode === "url" && text.trim().startsWith("http")) {
            analyzeUrl(text.trim());
          }
        }
      } catch (_) {
        toast("Trình duyệt không cấp quyền đọc clipboard. Hãy nhấn Ctrl+V.", "info");
        $("mainInput").focus();
      }
    });

    $("mainInput").addEventListener("input", () => {
      $("clearInputBtn").classList.toggle("hidden", !$("mainInput").value.trim());
    });

    $("clearInputBtn").addEventListener("click", () => {
      $("mainInput").value = "";
      $("clearInputBtn").classList.add("hidden");
      $("linkPreviewCard").classList.add("hidden");
      $("mainInput").focus();
    });

    $("analyzeBtn").addEventListener("click", () => analyzeUrl());

    $("mainInputForm").addEventListener("submit", (e) => {
      e.preventDefault();
      const val = $("mainInput").value.trim();
      if (!val) return;
      if (state.inputMode === "url") {
        // Smart detection: if user didn't paste a URL, search YouTube automatically!
        if (!/^https?:\/\//i.test(val)) {
          setInputMode("search-yt");
          runSearch(val, "YOUTUBE", 1);
          return;
        }
        enqueueDownload(val);
      } else if (state.inputMode === "search-yt") {
        runSearch(val, "YOUTUBE", 1);
      } else {
        runSearch(val, "TIKTOK", 1);
      }
    });

    // Preview card buttons
    $("previewOnlineVideoBtn").addEventListener("click", () => {
      if (state.currentPreview) openOnlinePreview(state.currentPreview.url, false);
    });
    $("previewOnlineAudioBtn").addEventListener("click", () => {
      if (state.currentPreview) openOnlinePreview(state.currentPreview.url, true);
    });
    $("previewDownloadBtn").addEventListener("click", () => {
      if (state.currentPreview) enqueueDownload(state.currentPreview.url);
    });

    // Search controls
    $("closeSearchBtn").addEventListener("click", () => {
      $("searchResultsSection").classList.add("hidden");
    });
    $("loadMoreSearchBtn").addEventListener("click", () => {
      if (state.searchHasMore) {
        runSearch(state.searchQuery, state.searchSource, state.searchPage + 1);
      }
    });

    // Tasks clear (revokes Blob URLs to free RAM and avoids extra API calls on Serverless)
    $("clearFinishedBtn").addEventListener("click", async () => {
      try {
        if (!state.serverlessMode) {
          await api("/api/downloads/finished", { method: "DELETE" });
        }
        for (const [id, t] of state.tasks.entries()) {
          if (["COMPLETED", "FAILED", "CANCELLED"].includes(t.status)) {
            (t.saved_blobs || []).forEach((b) => {
              if (b && b.blobUrl) URL.revokeObjectURL(b.blobUrl);
            });
            state.tasks.delete(id);
          }
        }
        renderTasks();
      } catch (err) {
        toast(err.message, "err");
      }
    });

    // Library controls
    document.querySelectorAll("#libraryFilterSwitch .seg-btn").forEach((b) => {
      b.addEventListener("click", () => {
        state.libraryKind = b.dataset.kind;
        document.querySelectorAll("#libraryFilterSwitch .seg-btn").forEach((x) => {
          x.classList.toggle("active", x === b);
        });
        loadLibrary();
      });
    });

    let searchTimer = null;
    $("librarySearchInput").addEventListener("input", (e) => {
      state.libraryQuery = e.target.value;
      clearTimeout(searchTimer);
      searchTimer = setTimeout(loadLibrary, 250);
    });
    $("refreshLibraryBtn").addEventListener("click", loadLibrary);
    $("clearAllHistoryBtn").addEventListener("click", () => {
      if (!confirm("Bạn có chắc muốn xóa toàn bộ lịch sử đã tải trên trình duyệt này?")) return;
      saveLocalHistory([]);
      loadLibrary();
      toast("Đã xóa toàn bộ lịch sử.", "ok");
    });

    $("copyBookmarkletBtn").addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(buildBookmarkletCode());
        toast("Đã sao chép mã Bookmarklet! Tạo dấu trang mới rồi dán vào ô URL.", "ok");
      } catch (_) {
        toast("Không thể sao chép tự động. Hãy kéo thả nút xanh lên thanh dấu trang.", "info");
      }
    });

    // Settings actions
    $("updateYtdlpBtn").addEventListener("click", async () => {
      const btn = $("updateYtdlpBtn");
      const msgEl = $("updateYtdlpMsg");
      btn.disabled = true;
      btn.innerHTML = `<span>Đang cập nhật yt-dlp...</span>`;
      msgEl.classList.add("hidden");
      try {
        const res = await api("/api/engine/update", { method: "POST" });
        msgEl.textContent = res.message;
        msgEl.classList.remove("hidden");
        toast(res.message, "ok");
        loadEngineInfo();
      } catch (err) {
        toast(err.message, "err");
      } finally {
        btn.disabled = false;
        btn.innerHTML = `${iconSvg("upload")}<span>Cập nhật yt-dlp mới nhất</span>`;
      }
    });

    $("uploadCookieFileBtn").addEventListener("click", async () => {
      const file = $("cookieFileInput").files[0];
      if (!file) {
        toast("Vui lòng chọn tệp cookies.txt trước.", "err");
        return;
      }
      const fd = new FormData();
      fd.append("file", file);
      try {
        await api("/api/cookies/upload", { method: "POST", body: fd });
        toast("Đã tải lên cookies.txt thành công!", "ok");
        $("cookieFileInput").value = "";
        loadEngineInfo();
      } catch (err) {
        toast(err.message, "err");
      }
    });

    $("saveCookieTextBtn").addEventListener("click", async () => {
      const content = $("cookieTextarea").value.trim();
      if (!content) {
        toast("Vui lòng dán nội dung cookies.txt.", "err");
        return;
      }
      try {
        await api("/api/cookies/text", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ content }),
        });
        toast("Đã lưu cookie thành công!", "ok");
        $("cookieTextarea").value = "";
        loadEngineInfo();
      } catch (err) {
        toast(err.message, "err");
      }
    });

    $("clearCookieBtn").addEventListener("click", async () => {
      if (!confirm("Xóa toàn bộ cookie đã lưu trên máy chủ?")) return;
      try {
        await api("/api/cookies", { method: "DELETE" });
        toast("Đã xóa cookie.", "ok");
        loadEngineInfo();
      } catch (err) {
        toast(err.message, "err");
      }
    });

    // Modal & Music bar controls
    $("closeMediaModalBtn").addEventListener("click", closeMediaModal);
    $("mediaModalBackdrop").addEventListener("click", closeMediaModal);
    document.querySelectorAll("#speedPicker .speed-btn").forEach((b) => {
      b.addEventListener("click", () => setMediaSpeed(Number(b.dataset.rate)));
    });
    $("modalQueueDownloadBtn").addEventListener("click", () => {
      if (state.modalTargetUrl) {
        enqueueDownload(state.modalTargetUrl);
        closeMediaModal();
      }
    });
    $("closeMusicBarBtn").addEventListener("click", () => {
      const p = $("globalAudioPlayer");
      p.pause();
      p.removeAttribute("src");
      $("musicBar").classList.add("hidden");
    });

    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && !$("mediaModal").classList.contains("hidden")) {
        closeMediaModal();
      }
    });
  }

  bindEvents();
  checkAuthAndBoot();
})();
