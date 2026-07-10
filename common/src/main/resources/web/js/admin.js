(function () {
    "use strict";

    const TOKEN_KEY = "analytics.adminToken";

    const tokenForm = document.getElementById("tokenForm");
    const tokenInput = document.getElementById("tokenInput");
    const searchForm = document.getElementById("adminSearchForm");
    const searchInput = document.getElementById("adminSearchInput");
    const results = document.getElementById("adminResults");
    const logoutBtn = document.getElementById("logoutBtn");

    function flagEmoji(cc) {
        if (!cc || cc.length !== 2) return "🌐";
        const A = 0x1F1E6, off = "A".charCodeAt(0);
        return String.fromCodePoint(A + cc.charCodeAt(0) - off,
                                    A + cc.charCodeAt(1) - off);
    }

    function escape(s) {
        return String(s ?? "").replace(/[&<>"']/g, c => ({
            "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;"
        }[c]));
    }

    function relativeTime(iso) {
        if (!iso) return "—";
        const diff = Date.now() - new Date(iso).getTime();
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

    function getToken() { return localStorage.getItem(TOKEN_KEY) || ""; }
    function setToken(v) {
        if (v) localStorage.setItem(TOKEN_KEY, v);
        else localStorage.removeItem(TOKEN_KEY);
        renderState();
    }

    async function api(path) {
        const r = await fetch(path, {
            headers: { Authorization: "Bearer " + getToken() }
        });
        const body = await r.json().catch(() => ({}));
        if (!r.ok) throw new Error(body.error || ("HTTP " + r.status));
        return body;
    }

    function isIpV4(s) { return /^(?:\d{1,3}\.){3}\d{1,3}$/.test(s); }
    function isUuid(s) { return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(s); }

    async function doSearch(query) {
        results.innerHTML = `<div class="card"><p class="empty">Searching…</p></div>`;
        try {
            if (isIpV4(query)) {
                const ip = await api("/api/admin/ip/" + encodeURIComponent(query));
                renderIp(ip);
                return;
            }
            if (isUuid(query)) {
                const p = await api("/api/admin/player/" + encodeURIComponent(query));
                renderPlayer(p);
                return;
            }
            const direct = await fetch("/api/admin/player/" + encodeURIComponent(query),
                { headers: { Authorization: "Bearer " + getToken() } });
            if (direct.ok) {
                renderPlayer(await direct.json());
                return;
            }
            const list = await api("/api/admin/search?q=" + encodeURIComponent(query));
            renderSearchResults(list.results || []);
        } catch (err) {
            results.innerHTML = `<div class="error">${escape(err.message)}</div>`;
        }
    }

    function renderSearchResults(rows) {
        if (rows.length === 0) {
            results.innerHTML = `<div class="card"><p class="empty">No matches.</p></div>`;
            return;
        }
        const items = rows.map(p => {
            const uuid = p.uuid.replace(/-/g, "");
            return `
                <li class="player-row" data-name="${escape(p.username)}">
                    <div class="left">
                        <img class="head" loading="lazy"
                             src="https://minotar.net/helm/${uuid}/28.png" alt="" />
                        <div>
                            <div class="name">${flagEmoji(p.countryCode)} ${escape(p.username)}</div>
                            <div class="sub">${p.totalJoins} joins · ${p.uniqueIps} IPs · last ${relativeTime(p.lastSeen)}</div>
                        </div>
                    </div>
                    <button class="link-button" data-lookup="${escape(p.username)}">open</button>
                </li>
            `;
        }).join("");
        results.innerHTML = `
            <div class="card">
                <div class="section-label">${rows.length} matches</div>
                <ul class="player-list">${items}</ul>
            </div>
        `;
        results.querySelectorAll("[data-lookup]").forEach(el => {
            el.addEventListener("click", () => {
                searchInput.value = el.dataset.lookup;
                doSearch(el.dataset.lookup);
            });
        });
    }

    function renderPlayer(p) {
        const uuid = p.uuid.replace(/-/g, "");
        const linked = (p.linkedAccounts || []).map(a => {
            const u = a.uuid.replace(/-/g, "");
            return `
                <li class="player-row">
                    <div class="left">
                        <img class="head" loading="lazy"
                             src="https://minotar.net/helm/${u}/28.png" alt="" />
                        <div>
                            <div class="name">${flagEmoji(a.countryCode)} ${escape(a.username)}</div>
                            <div class="sub">${a.totalJoins} joins · last ${relativeTime(a.lastSeen)}</div>
                        </div>
                    </div>
                    <button class="link-button" data-lookup="${escape(a.username)}">open</button>
                </li>
            `;
        }).join("");
        const joins = (p.recentJoins || []).map(j => `
            <li class="player-row">
                <div class="left">
                    <div>
                        <div class="name">${flagEmoji(j.countryCode)} <span class="ipmask">${escape(j.ip)}</span></div>
                        <div class="sub">${escape(j.country || "Unknown")} · ${relativeTime(j.joinedAt)}</div>
                    </div>
                </div>
                <button class="link-button" data-lookup="${escape(j.ip)}">open ip</button>
            </li>
        `).join("");

        results.innerHTML = `
            <div class="card">
                <div class="card__header">
                    <div class="card__title">
                        <img class="head" loading="lazy"
                             src="https://minotar.net/helm/${uuid}/32.png" alt=""
                             style="width:32px;height:32px;border-radius:6px" />
                        <span>${flagEmoji(p.countryCode)} ${escape(p.username)}</span>
                    </div>
                    <span class="sub">${escape(p.uuid)}</span>
                </div>

                <div class="meta">
                    <div class="meta__cell"><div class="meta__label">Total joins</div><div class="meta__value">${p.totalJoins.toLocaleString()}</div></div>
                    <div class="meta__cell"><div class="meta__label">Unique IPs</div><div class="meta__value">${p.uniqueIps.toLocaleString()}</div></div>
                    <div class="meta__cell"><div class="meta__label">First seen</div><div class="meta__value">${relativeTime(p.firstSeen)}</div></div>
                    <div class="meta__cell"><div class="meta__label">Last seen</div><div class="meta__value">${relativeTime(p.lastSeen)}</div></div>
                </div>

                <div class="section-label">Linked accounts (${(p.linkedAccounts || []).length})</div>
                ${linked ? `<ul class="player-list">${linked}</ul>` : `<p class="empty">No linked accounts.</p>`}

                <div class="section-label">Recent joins (raw IPs)</div>
                ${joins ? `<ul class="player-list">${joins}</ul>` : `<p class="empty">No join records.</p>`}
            </div>
        `;
        results.querySelectorAll("[data-lookup]").forEach(el => {
            el.addEventListener("click", () => {
                searchInput.value = el.dataset.lookup;
                doSearch(el.dataset.lookup);
            });
        });
    }

    function renderIp(data) {
        const players = (data.players || []).map(p => {
            const uuid = p.uuid.replace(/-/g, "");
            return `
                <li class="player-row">
                    <div class="left">
                        <img class="head" loading="lazy"
                             src="https://minotar.net/helm/${uuid}/28.png" alt="" />
                        <div>
                            <div class="name">${escape(p.username)}</div>
                            <div class="sub">${p.joinsFromIp} joins · last ${relativeTime(p.lastSeen)}</div>
                        </div>
                    </div>
                    <button class="link-button" data-lookup="${escape(p.username)}">open</button>
                </li>
            `;
        }).join("");

        results.innerHTML = `
            <div class="card">
                <div class="card__header">
                    <div class="card__title">
                        <span class="flag">${flagEmoji(data.countryCode)}</span>
                        <span class="ipmask">${escape(data.ip)}</span>
                    </div>
                    <span class="sub">${escape(data.country || "Unknown")}</span>
                </div>

                <div class="meta">
                    <div class="meta__cell"><div class="meta__label">Players</div><div class="meta__value">${data.uniquePlayers.toLocaleString()}</div></div>
                    <div class="meta__cell"><div class="meta__label">Total joins</div><div class="meta__value">${data.totalJoins.toLocaleString()}</div></div>
                    <div class="meta__cell"><div class="meta__label">First seen</div><div class="meta__value">${relativeTime(data.firstSeen)}</div></div>
                    <div class="meta__cell"><div class="meta__label">Last seen</div><div class="meta__value">${relativeTime(data.lastSeen)}</div></div>
                </div>

                <div class="section-label">Accounts from this IP</div>
                ${players ? `<ul class="player-list">${players}</ul>` : `<p class="empty">None.</p>`}
            </div>
        `;
        results.querySelectorAll("[data-lookup]").forEach(el => {
            el.addEventListener("click", () => {
                searchInput.value = el.dataset.lookup;
                doSearch(el.dataset.lookup);
            });
        });
    }

    function renderState() {
        const hasToken = !!getToken();
        tokenForm.hidden = hasToken;
        searchForm.hidden = !hasToken;
        logoutBtn.hidden = !hasToken;
        if (hasToken) searchInput.focus();
        else { results.innerHTML = ""; tokenInput.focus(); }
    }

    tokenForm.addEventListener("submit", e => {
        e.preventDefault();
        const v = tokenInput.value.trim();
        if (v) setToken(v);
        tokenInput.value = "";
    });

    searchForm.addEventListener("submit", e => {
        e.preventDefault();
        const q = searchInput.value.trim();
        if (q) doSearch(q);
    });

    logoutBtn.addEventListener("click", () => setToken(""));

    renderState();
})();
