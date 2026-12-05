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
  function scanPageVideos() {
    const unesc = (s) =>
      s
        .replace(/\\\//g, "/")
        .replace(/\\u0026/g, "&")
        .replace(/\\u0025/g, "%")
        .replace(/&amp;/g, "&");

    const pageText = Array.from(document.scripts || [])
      .map((s) => s.textContent || "")
      .join("\n");
    const currentId = (location.href.match(/(?:reel|reels|videos|v=)\/?(\d{6,})/) || [])[1] || "";

    const patterns = [
      ["HD", /"browser_native_hd_url"\s*:\s*"(https?:[^"]+)"/g],
      ["HD", /"playable_url_quality_hd"\s*:\s*"(https?:[^"]+)"/g],
      ["HD", /"hd_src"\s*:\s*"(https?:[^"]+)"/g],
      ["SD", /"browser_native_sd_url"\s*:\s*"(https?:[^"]+)"/g],
      ["SD", /"playable_url"\s*:\s*"(https?:[^"]+)"/g],
      ["SD", /"sd_src"\s*:\s*"(https?:[^"]+)"/g],
    ];

    const found = [];
    const seen = new Set();
    const pushUrl = (label, raw, score) => {
      const u = unesc(raw || "").trim();
      if (!u.startsWith("http") || seen.has(u)) return;
      seen.add(u);
      found.push({ label, url: u, score });
    };

    let blocks = [pageText];
    if (currentId && pageText.includes(currentId)) {
      const idx = pageText.indexOf(currentId);
      blocks = [pageText.slice(Math.max(0, idx - 6000), idx + 14000), pageText];
    }

    blocks.forEach((blk, bIdx) => {
      patterns.forEach(([lbl, re]) => {
        re.lastIndex = 0;
        let m;
        while ((m = re.exec(blk)) !== null) {
          pushUrl(lbl, m[1], (bIdx === 0 ? 10 : 0) + (lbl === "HD" ? 5 : 1));
          if (found.length >= 12) break;
        }
      });
    });

    document.querySelectorAll("video").forEach((v) => {
      const src = v.currentSrc || v.src || "";
      if (src.startsWith("http")) pushUrl("Video", src, 10);
      Object.keys(v).forEach((k) => {
        if (!k.startsWith("__react")) return;
        const walk = (obj, d, vis) => {
          if (!obj || typeof obj !== "object" || d > 7 || vis.has(obj)) return;
          vis.add(obj);
          let ks;
          try { ks = Object.keys(obj); } catch (_) { return; }
          ks.forEach((key) => {
            let val;
            try { val = obj[key]; } catch (_) { return; }
            if (typeof val === "string" && val.startsWith("http")) {
              if (key === "browser_native_hd_url" || key === "playable_url_quality_hd" || key === "hdSrc") {
                pushUrl("HD", val, 20);
              } else if (key === "browser_native_sd_url" || key === "playable_url" || key === "sdSrc") {
                pushUrl("SD", val, 15);
              } else if (key === "src" && val.includes("fbcdn.net") && val.includes(".mp4")) {
                pushUrl("MP4", val, 14);
              }
            } else if (val && typeof val === "object" && ["videoData", "props", "memoizedProps", "return", "media", "playableVideo", "video", "0"].includes(key)) {
              walk(val, d + 1, vis);
            }
          });
        };
        walk(v[k], 0, new Set());
      });
    });

    if (window.performance && performance.getEntriesByType) {
      const perf = performance.getEntriesByType("resource") || [];
      for (let i = perf.length - 1; i >= 0 && found.length < 18; i--) {
        const name = perf[i].name || "";
        if (name.includes("fbcdn.net") && name.includes(".mp4")) {
          pushUrl("Stream", name.replace(/[&?](?:bytestart|byteend)=\d+/g, ""), 6);
        }
      }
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
