(() => {
  "use strict";

  const statusText = document.getElementById("statusText");
  const videoList = document.getElementById("videoList");
  const webUrlInput = document.getElementById("webUrlInput");
  const sendToWebBtn = document.getElementById("sendToWebBtn");

  // Load saved Download All Web URL
  chrome.storage.local.get(["webBaseUrl"], (res) => {
    if (res.webBaseUrl) webUrlInput.value = res.webBaseUrl;
  });

  webUrlInput.addEventListener("change", () => {
    const val = webUrlInput.value.trim().replace(/\/+$/, "");
    chrome.storage.local.set({ webBaseUrl: val });
  });

  function sanitizeFilename(title, suffix) {
    const clean = (title || "video")
      .replace(/[<>:"/\\|?*\x00-\x1f\r\n]+/g, " ")
      .replace(/\s+/g, " ")
      .trim()
      .slice(0, 90) || "video";
    return `${clean}_${suffix}.mp4`;
  }

  // Runs inside the active tab — NEVER accesses document.cookie
  async function scanPageVideos() {
    const unesc = (s) =>
      String(s || "")
        .replace(/\\u003C/gi, "<")
        .replace(/\\u003E/gi, ">")
        .replace(/\\\//g, "/")
        .replace(/\\u0026/g, "&")
        .replace(/\\u0025/g, "%")
        .replace(/&amp;/g, "&")
        .trim();

    const found = [];
    const seen = new Set();
    const pushUrl = (label, raw, score) => {
      const u = unesc(raw);
      if (!u.startsWith("http") || seen.has(u)) return;
      if (/\.(jpg|jpeg|png|webp)(\?|$)/i.test(u)) return;
      seen.add(u);
      found.push({ label, url: u, score });
    };

    const currentId = (location.href.match(/(?:reel|reels|videos|v=)\/?(\d{6,})/) || [])[1] || "";

    const scanText = (text, baseScore) => {
      if (!text) return;
      let blocks = [text];
      if (currentId && text.includes(currentId)) {
        const idx = text.indexOf(currentId);
        blocks = [text.slice(Math.max(0, idx - 12000), idx + 35000), text];
      }
      const patterns = [
        ["HD", /"progressive_url"\s*:\s*"(https?:[^"]+)"[^}]{0,200}"quality"\s*:\s*"HD"/g],
        ["HD", /"quality"\s*:\s*"HD"[^}]{0,200}"progressive_url"\s*:\s*"(https?:[^"]+)"/g],
        ["HD", /"browser_native_hd_url"\s*:\s*"(https?:[^"]+)"/g],
        ["HD", /"playable_url_quality_hd"\s*:\s*"(https?:[^"]+)"/g],
        ["HD", /"hd_src"\s*:\s*"(https?:[^"]+)"/g],
        ["MP4", /"progressive_url"\s*:\s*"(https?:[^"]+)"/g],
        ["SD", /"browser_native_sd_url"\s*:\s*"(https?:[^"]+)"/g],
        ["SD", /"playable_url"\s*:\s*"(https?:[^"]+)"/g],
        ["SD", /"sd_src"\s*:\s*"(https?:[^"]+)"/g],
      ];
      blocks.forEach((blk, bIdx) => {
        const bonus = bIdx === 0 && blocks.length > 1 ? 15 : 0;
        patterns.forEach(([lbl, re]) => {
          re.lastIndex = 0;
          let m;
          while ((m = re.exec(blk)) !== null) {
            pushUrl(lbl, m[1], baseScore + bonus + (lbl === "HD" ? 8 : lbl === "MP4" ? 5 : 2));
            if (found.length >= 24) break;
          }
        });
      });
    };

    const walkDeep = (obj, d, vis) => {
      if (!obj || typeof obj !== "object" || d > 5 || vis.has(obj)) return;
      vis.add(obj);
      let ks;
      try { ks = Object.keys(obj); } catch (_) { return; }
      for (let i = 0; i < ks.length && i < 60; i++) {
        const key = ks[i];
        if (["return", "sibling", "child", "stateNode", "_owner"].includes(key)) continue;
        let val;
        try { val = obj[key]; } catch (_) { continue; }
        if (typeof val === "string" && val.startsWith("http")) {
          if (["browser_native_hd_url", "playable_url_quality_hd", "hdSrc", "hd_src"].includes(key)) {
            pushUrl("HD", val, 30);
          } else if (key === "progressive_url") {
            const q = (obj.metadata && obj.metadata.quality) || "MP4";
            pushUrl(q, val, q === "HD" ? 32 : 26);
          } else if (["browser_native_sd_url", "playable_url", "sdSrc", "sd_src"].includes(key)) {
            pushUrl("SD", val, 22);
          } else if ((key === "src" || key === "url") && val.includes("fbcdn.net") && (val.includes(".mp4") || val.includes("/o1/v/t2/"))) {
            pushUrl("MP4", val, 18);
          }
        } else if (val && typeof val === "object") {
          walkDeep(val, d + 1, vis);
        }
      }
    };

    const pageText = Array.from(document.scripts || [])
      .map((s) => s.textContent || "")
      .filter((t) => t.includes("progressive_url") || t.includes("playable_url") || t.includes("browser_native_") || t.includes("hd_src"))
      .join("\n");
    scanText(pageText, 10);

    document.querySelectorAll("video").forEach((v) => {
      const src = v.currentSrc || v.src || "";
      if (src.startsWith("http")) pushUrl("Video", src, 14);
      Object.keys(v).forEach((k) => {
        if (!k.startsWith("__reactFiber") && !k.startsWith("__reactInternalInstance")) return;
        let cur = v[k];
        let steps = 0;
        while (cur && steps < 24) {
          if (cur.memoizedProps) walkDeep(cur.memoizedProps, 0, new Set());
          cur = cur.return;
          steps++;
        }
      });
    });

    if (window.performance && performance.getEntriesByType) {
      const perf = performance.getEntriesByType("resource") || [];
      for (let i = perf.length - 1; i >= 0 && found.length < 24; i--) {
        const name = perf[i].name || "";
        if (name.includes("fbcdn.net") && (name.includes(".mp4") || name.includes("/o1/v/t2/"))) {
          pushUrl("Stream", name.replace(/[&?](?:bytestart|byteend)=\d+/g, ""), 6);
        }
      }
    }

    if (!found.length) {
      try {
        const resp = await fetch(location.href, { credentials: "include" });
        const html = await resp.text();
        scanText(html, 25);
      } catch (_) {}
    }

    found.sort((a, b) => b.score - a.score);
    return {
      title: document.title || "video",
      pageUrl: location.href,
      items: found.slice(0, 6),
    };
  }

  async function init() {
    const [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
    if (!tab || !tab.id || !tab.url || !tab.url.startsWith("http")) {
      statusText.textContent = "Hãy mở một trang video (Facebook, Instagram, YouTube, TikTok...) trước.";
      sendToWebBtn.disabled = true;
      return;
    }

    sendToWebBtn.addEventListener("click", () => {
      const base = webUrlInput.value.trim().replace(/\/+$/, "");
      if (!base) {
        statusText.textContent = "Hãy nhập địa chỉ trang Vercel Download All Web ở ô bên dưới trước.";
        webUrlInput.focus();
        return;
      }
      chrome.storage.local.set({ webBaseUrl: base });
      chrome.tabs.create({ url: `${base}/?url=${encodeURIComponent(tab.url)}` });
    });

    try {
      const results = await chrome.scripting.executeScript({
        target: { tabId: tab.id },
        func: scanPageVideos,
      });
      const data = results && results[0] && results[0].result;
      if (!data || !data.items || !data.items.length) {
        statusText.textContent =
          "Không thấy luồng MP4 trực tiếp trên trang này (ví dụ YouTube/TikTok). Hãy bấm phát video rồi thử lại, hoặc gửi link sang Download All Web bên dưới.";
        return;
      }

      statusText.textContent = `Tìm thấy ${data.items.length} luồng video trực tiếp — bấm để lưu thẳng về máy:`;
      data.items.forEach((item, idx) => {
        const btn = document.createElement("button");
        btn.className = "btn btn-primary";
        btn.textContent = `⬇ Lưu ${item.label} #${idx + 1} về máy`;
        btn.addEventListener("click", () => {
          btn.disabled = true;
          btn.textContent = "⏳ Đang lưu về máy...";
          chrome.downloads.download(
            {
              url: item.url,
              filename: sanitizeFilename(data.title, `${item.label}_${idx + 1}`),
              saveAs: false,
            },
            () => {
              if (chrome.runtime.lastError) {
                btn.textContent = "❌ Lỗi: " + chrome.runtime.lastError.message;
              } else {
                btn.textContent = "✅ Đã bắt đầu lưu về máy!";
              }
              btn.disabled = false;
            }
          );
        });
        videoList.appendChild(btn);
      });
    } catch (err) {
      statusText.textContent = "Không thể quét trang này: " + err.message;
    }
  }

  init();
})();
