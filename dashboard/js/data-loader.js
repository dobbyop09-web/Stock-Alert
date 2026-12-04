import { state } from "./state.js";
import { render, renderSectorList, setCompanyLogos } from "./render.js";
import { timeAgo } from "./utils.js";

const BASE_URL = "https://tiny-art-8473.dobbyop09.workers.dev";
const VALID_STATUSES = ["Triggered", "Near", "Watch", "Far"];

// US feed sends statuses like "ABOVE", which the dashboard doesn't know.
// Keep the feed's status if it is already one of ours, otherwise derive it
// with the same rules stock-config.html uses.
function normalizeStatus(row) {
    const given = VALID_STATUSES.find(
        s => s.toLowerCase() === String(row.status || "").toLowerCase()
    );
    if (given) return given;

    const price = Number(row.currentPrice);
    const alert = Number(row.alertPrice);
    const low = row.dayLow != null ? Number(row.dayLow) : null;
    const distance = row.distance != null
        ? Number(row.distance)
        : (alert ? ((price - alert) / alert) * 100 : null);

    if (distance == null || Number.isNaN(distance)) return "Far";
    if (distance <= 0 || (low != null && low <= alert)) return "Triggered";
    if (distance <= 5) return "Near";
    if (distance <= 15) return "Watch";
    return "Far";
}

function normalizeUsRows(rows) {
    if (!Array.isArray(rows)) return [];
    return rows
        .filter(r => r && r.symbol)
        .map(r => ({
            ...r,
            sheet: r.sheet || "US",
            status: normalizeStatus(r)
        }));
}

// A failure in the US feed must never break the main dashboard.
async function fetchUsRows() {
    try {
        const res = await fetch(`${BASE_URL}/dashboard-us?t=${Date.now()}`);
        if (!res.ok) throw new Error(`Status ${res.status}`);
        return normalizeUsRows(await res.json());
    } catch (e) {
        console.warn("Unable to load /dashboard-us", e);
        return [];
    }
}

export async function loadDashboard() {
    try {
        const [dataRes, metaRes, logoRes, usRows] = await Promise.all([
            fetch(`${BASE_URL}/dashboard-data?t=${Date.now()}`),
            fetch(`${BASE_URL}/dashboard-status?t=${Date.now()}`),
            fetch(`${BASE_URL}/logo.json?t=${Date.now()}`, { cache: "no-cache" }),
            fetchUsRows()
        ]);

        const data = await dataRes.json();
        const meta = await metaRes.json();

        let logoData = {};

        try {
            if (logoRes.ok) {
                logoData = await logoRes.json();
            }
        } catch (logoError) {
            console.warn("Unable to load logo.json", logoError);
        }

        setCompanyLogos(logoData);

        // Exclude ETFs from dashboard, and drop any stale "US" rows from the
        // main feed so /dashboard-us is the single source for that sheet.
        const indiaRows = data.filter(row => {
            const sheet = row.sheet?.toLowerCase();
            return sheet !== "etf" && sheet !== "us";
        });

        const filteredData = [...indiaRows, ...usRows];

        state.allRows = filteredData;
        state.rows = [...filteredData];
        state.contextRows = [...filteredData];

        renderSectorList(filteredData);

        const updated = new Date(meta.lastUpdated);
        const subline = document.getElementById("subline");

        subline.innerText = `🟢 Updated ${timeAgo(updated)}`;
        subline.title =
            `Last updated: ${updated.toLocaleString()}\n` +
            `Generated in ${(meta.generationTimeMs / 1000).toFixed(1)} sec`;

        render();

    } catch (e) {
        document.getElementById("subline").innerText =
            "Unable to load dashboard data.";

        console.error(e);
    }
}