(function () {
    "use strict";

    const form = document.getElementById("lookupForm");
    const input = document.getElementById("lookupInput");
    const results = document.getElementById("results");
    const statsEl = document.getElementById("globalStats");
    const serverNameEl = document.getElementById("serverName");

    const WINDOWS = [
        { key: "day",   label: "24h" },
        { key: "week",  label: "7d" },
        { key: "month", label: "30d" },
        { key: "all",   label: "All" }
    ];

    let currentWindow = "all";
    let currentQuery = "";

    function relativeTime(iso) {
        if (!iso) return "—";
        const t = new Date(iso).getTime();
        const diff = Date.now() - t;
        const m = Math.floor(diff / 60000);
        if (m < 1) return "just now";
        if (m < 60) return m + "m ago";
        const h = Math.floor(m / 60);
        if (h < 24) return h + "h ago";
        const d = Math.floor(h / 24);
        if (d < 30) return d + "d ago";
        const mo = Math.floor(d / 30);
        if (mo < 12) return mo + "mo ago";
        return Math.floor(mo / 12) + "y ago";
    }

    function escape(s) {
        return String(s ?? "").replace(/[&<>"']/g, c => ({
            "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
        }[c]));
    }

    function loadStats() {
        fetch("/api/stats").then(r => r.json()).then(s => {
            if (s.serverName) serverNameEl.textContent = s.serverName + " · Analytics";
            const parts = [];
            parts.push(`${s.totalHosts.toLocaleString()} addresses`);
            parts.push(`${s.totalPlayers.toLocaleString()} unique players`);
            parts.push(`${s.totalJoins.toLocaleString()} total joins`);
            statsEl.textContent = parts.join(" · ");
        }).catch(() => {});
    }

    function renderError(msg) {
        results.hidden = false;
        results.innerHTML = `<div class="error">${escape(msg)}</div>`;
    }

    function renderEmpty(query) {
        results.hidden = false;
        results.innerHTML = `
            <div class="card">
                <div class="card__header">
                    <div class="card__title">No records for ${escape(query)}</div>
                </div>
                <p class="empty">
                    Nobody has joined through that address yet.
                    Make sure it&rsquo;s the exact hostname a player would type to connect.
                </p>
            </div>
        `;
    }

    function windowsBar(active) {
        return `
            <div class="windows" role="tablist">
                ${WINDOWS.map(w => `
                    <button type="button"
                            class="windows__btn ${w.key === active ? "is-active" : ""}"
                            data-window="${w.key}"
                            role="tab"
                            aria-selected="${w.key === active}">
                        ${w.label}
                    </button>
                `).join("")}
            </div>
        `;
    }

    function chartSvg(series, bucketMs) {
        if (!series || series.length === 0) {
            return `<p class="empty" style="padding:14px">No joins in this window.</p>`;
        }
        const W = 600, H = 110, padL = 28, padR = 6, padT = 6, padB = 18;
        const max = Math.max(1, ...series.map(b => b.joins));
        const totalJoins = series.reduce((a, b) => a + b.joins, 0);
        const barW = (W - padL - padR) / series.length;
        const innerH = H - padT - padB;

        const bars = series.map((b, i) => {
            const h = Math.round((b.joins / max) * innerH);
            const x = padL + i * barW;
            const y = padT + (innerH - h);
            const w = Math.max(1, barW - 1);
            const cls = b.joins === 0 ? "bar bar--empty" : "bar";
            const title = `${formatBucket(b.ts, bucketMs)}: ${b.joins} joins, ${b.uniques} unique`;
            const rectH = Math.max(h, b.joins === 0 ? 2 : 1);
            const rectY = b.joins === 0 ? padT + innerH - 2 : y;
            return `<rect class="${cls}" x="${x.toFixed(2)}" y="${rectY.toFixed(2)}" width="${w.toFixed(2)}" height="${rectH}" rx="1"><title>${title}</title></rect>`;
        }).join("");

        const firstLabel = formatBucket(series[0].ts, bucketMs);
        const lastLabel = formatBucket(series[series.length - 1].ts, bucketMs);

        return `
            <div class="chart">
                <div class="chart__header">
                    <span>Joins over time</span>
                    <span>Peak: ${max.toLocaleString()}</span>
                </div>
                <svg class="chart__svg" viewBox="0 0 ${W} ${H}" preserveAspectRatio="none" role="img" aria-label="Joins per bucket">
                    <text class="axis" x="${padL - 4}" y="${padT + 8}" text-anchor="end">${max}</text>
                    <text class="axis" x="${padL - 4}" y="${padT + innerH}" text-anchor="end">0</text>
                    ${bars}
                    <text class="axis" x="${padL}" y="${H - 4}" text-anchor="start">${escape(firstLabel)}</text>
                    <text class="axis" x="${W - padR}" y="${H - 4}" text-anchor="end">${escape(lastLabel)}</text>
                </svg>
                <div class="chart__legend">
                    <span>${series.length} bucket${series.length === 1 ? "" : "s"}</span>
                    <span>${totalJoins.toLocaleString()} joins shown</span>
                </div>
            </div>
        `;
    }

    function formatBucket(ts, bucketMs) {
        const d = new Date(ts);
        const HOUR = 60 * 60 * 1000;
        const DAY = 24 * HOUR;
        if (bucketMs < DAY) {
            return d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
        }
        if (bucketMs <= DAY * 7) {
            return d.toLocaleDateString([], { month: "short", day: "numeric" });
        }
        return d.toLocaleDateString([], { month: "short", year: "2-digit" });
    }

    function renderResults(data) {
        results.hidden = false;

        if (!data.found) {
            renderEmpty(data.query);
            return;
        }

        const players = (data.players || []).map(p => {
            const uuid = p.uuid.replace(/-/g, "");
            return `
                <li class="player-row">
                    <div class="left">
                        <img class="head" loading="lazy"
                             src="https://minotar.net/helm/${uuid}/28.png"
                             onerror="this.src='https://minotar.net/avatar/${uuid}/28.png';this.onerror=null;"
                             alt="" />
                        <div>
                            <div class="name">${escape(p.username)}</div>
                            <div class="sub">First seen ${relativeTime(p.firstSeen)} · last ${relativeTime(p.lastSeen)}</div>
                        </div>
                    </div>
                    <div class="joins">${p.joinsFromHost.toLocaleString()} joins</div>
                </li>
            `;
        }).join("");

        const emptyWindow = data.totalJoins === 0;
        const playerSection = emptyWindow
            ? `<p class="empty">No joins in this window. Try expanding it.</p>`
            : (players ? `<ul class="player-list">${players}</ul>` : `<p class="empty">No accounts recorded.</p>`);

        results.innerHTML = `
            <div class="card">
                <div class="card__header">
                    <div class="card__title">
                        <span class="flag">🔗</span>
                        <span class="ipmask">${escape(data.host)}</span>
                    </div>
                    ${windowsBar(data.window)}
                </div>

                <div class="meta">
                    <div class="meta__cell" title="Distinct accounts that joined through this address in the selected window">
                        <div class="meta__label">Unique players</div>
                        <div class="meta__value">${data.uniquePlayers.toLocaleString()}</div>
                    </div>
                    <div class="meta__cell" title="Every join event in the selected window, including rejoins">
                        <div class="meta__label">Total joins</div>
                        <div class="meta__value">${data.totalJoins.toLocaleString()}</div>
                    </div>
                    <div class="meta__cell">
                        <div class="meta__label">First seen</div>
                        <div class="meta__value">${relativeTime(data.firstSeen)}</div>
                    </div>
                    <div class="meta__cell">
                        <div class="meta__label">Last seen</div>
                        <div class="meta__value">${relativeTime(data.lastSeen)}</div>
                    </div>
                </div>

                ${chartSvg(data.series, data.bucketMs)}

                <div class="section-label">
                    Accounts that joined through this address
                    ${data.window !== "all" ? `<span style="color:var(--muted);text-transform:none;letter-spacing:0">&nbsp;&middot; lifetime: ${data.lifetimeJoins.toLocaleString()} joins</span>` : ""}
                </div>
                ${playerSection}
            </div>
        `;

        results.querySelectorAll(".windows__btn").forEach(btn => {
            btn.addEventListener("click", () => {
                const w = btn.dataset.window;
                if (w === currentWindow) return;
                currentWindow = w;
                doLookup(currentQuery, currentWindow);
            });
        });
    }

    function doLookup(query, window) {
        const btn = form.querySelector("button");
        btn.disabled = true;
        results.hidden = true;

        fetch(`/api/lookup?q=${encodeURIComponent(query)}&window=${encodeURIComponent(window)}`)
            .then(async r => {
                const body = await r.json().catch(() => ({}));
                if (!r.ok) {
                    renderError(body.error || "Lookup failed.");
                    return;
                }
                renderResults(body);
            })
            .catch(() => renderError("Network error. Try again."))
            .finally(() => { btn.disabled = false; });
    }

    form.addEventListener("submit", e => {
        e.preventDefault();
        const q = input.value.trim();
        if (!q) return;
        currentQuery = q;
        doLookup(q, currentWindow);
    });

    loadStats();
})();
