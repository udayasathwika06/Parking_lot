(() => {
    const state = {
        data: null,
        selectedVehicleType: "CAR",
        selectedSlotId: null,
        activeTab: "active",
        filters: {
            search: "",
            floor: "ALL",
            type: "ALL",
            status: "ALL"
        }
    };

    const el = {
        toast: document.getElementById("toast"),
        ratePills: document.getElementById("ratePills"),
        kpiTotal: document.getElementById("kpiTotal"),
        kpiAvailable: document.getElementById("kpiAvailable"),
        kpiTypeAvailability: document.getElementById("kpiTypeAvailability"),
        kpiOccupied: document.getElementById("kpiOccupied"),
        kpiOccupancy: document.getElementById("kpiOccupancy"),
        kpiRevenue: document.getElementById("kpiRevenue"),
        kpiCompleted: document.getElementById("kpiCompleted"),
        parkForm: document.getElementById("parkForm"),
        plateInput: document.getElementById("plateInput"),
        driverInput: document.getElementById("driverInput"),
        floorSelect: document.getElementById("floorSelect"),
        vehicleSelector: document.getElementById("vehicleSelector"),
        selectedSlotBox: document.getElementById("selectedSlotBox"),
        selectedSlotText: document.getElementById("selectedSlotText"),
        clearSlotBtn: document.getElementById("clearSlotBtn"),
        exitForm: document.getElementById("exitForm"),
        exitInput: document.getElementById("exitInput"),
        searchInput: document.getElementById("searchInput"),
        filterFloor: document.getElementById("filterFloor"),
        filterType: document.getElementById("filterType"),
        filterStatus: document.getElementById("filterStatus"),
        parkingMap: document.getElementById("parkingMap"),
        activeTabCount: document.getElementById("activeTabCount"),
        historyTabCount: document.getElementById("historyTabCount"),
        activeTableBody: document.getElementById("activeTableBody"),
        historyTableBody: document.getElementById("historyTableBody"),
        activeTabPanel: document.getElementById("activeTabPanel"),
        historyTabPanel: document.getElementById("historyTabPanel"),
        refreshBtn: document.getElementById("refreshBtn"),
        resetLotBtn: document.getElementById("resetLotBtn"),
        modalOverlay: document.getElementById("modalOverlay"),
        modalTitle: document.getElementById("modalTitle"),
        modalBody: document.getElementById("modalBody"),
        modalFooter: document.getElementById("modalFooter"),
        modalCloseBtn: document.getElementById("modalCloseBtn")
    };

    let toastTimer = null;

    function showToast(message, type = "info") {
        clearTimeout(toastTimer);
        el.toast.textContent = message;
        el.toast.className = `toast ${type}`;
        toastTimer = setTimeout(() => {
            el.toast.classList.add("hidden");
        }, 4500);
    }

    async function api(url, options = {}) {
        const res = await fetch(url, {
            headers: { "Content-Type": "application/json" },
            ...options
        });
        const payload = await res.json().catch(() => ({}));
        if (!res.ok) {
            throw new Error(payload.error || `Request failed (${res.status})`);
        }
        return payload;
    }

    function escapeHtml(text) {
        const div = document.createElement("div");
        div.textContent = text == null ? "" : String(text);
        return div.innerHTML;
    }

    function formatMoney(amount) {
        return `$${Number(amount || 0).toFixed(2)}`;
    }

    function formatTime(iso) {
        if (!iso) return "—";
        const d = new Date(iso);
        return d.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" });
    }

    function formatDuration(seconds) {
        const s = Math.max(0, Number(seconds || 0));
        const hrs = Math.floor(s / 3600);
        const mins = Math.floor((s % 3600) / 60);
        const secs = s % 60;
        if (hrs > 0) return `${hrs}h ${mins}m`;
        if (mins > 0) return `${mins}m ${secs}s`;
        return `${secs}s`;
    }

    function canFit(slotType, vehicleType) {
        if (vehicleType === "MOTORCYCLE") return true;
        if (vehicleType === "CAR") return slotType === "CAR" || slotType === "LARGE";
        if (vehicleType === "TRUCK") return slotType === "LARGE";
        return false;
    }

    async function loadState() {
        try {
            state.data = await api("/api/state");
            renderAll();
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    function renderAll() {
        if (!state.data) return;
        renderSummary();
        renderSelectedSlotBox();
        renderMap();
        renderTables();
    }

    function renderSummary() {
        const { summary, rates } = state.data;
        el.kpiTotal.textContent = summary.totalSlots;
        el.kpiAvailable.textContent = summary.availableSlots;
        el.kpiOccupied.textContent = summary.occupiedSlots;
        el.kpiOccupancy.textContent = `Occupancy: ${summary.occupancyPercent}%`;
        el.kpiRevenue.textContent = formatMoney(summary.totalRevenue);
        el.kpiCompleted.textContent = `${summary.completedCount} completed check-out${summary.completedCount === 1 ? "" : "s"}`;

        const avail = summary.availableBySlotType || {};
        el.kpiTypeAvailability.textContent = `Bike: ${avail.BIKE ?? 0} · Car: ${avail.CAR ?? 0} · Truck/Large: ${avail.LARGE ?? 0}`;

        if (Array.isArray(rates)) {
            el.ratePills.innerHTML = rates
                .map(r => `<span class="rate-pill">${escapeHtml(r.displayName)}: ${formatMoney(r.hourlyRate)}/hr</span>`)
                .join("");
        }
    }

    function renderSelectedSlotBox() {
        if (state.selectedSlotId) {
            el.selectedSlotBox.classList.add("manual");
            el.selectedSlotText.textContent = `Selected slot: ${state.selectedSlotId}`;
            el.clearSlotBtn.classList.remove("hidden");
        } else {
            el.selectedSlotBox.classList.remove("manual");
            el.selectedSlotText.textContent = "Auto-assign best available slot";
            el.clearSlotBtn.classList.add("hidden");
        }
    }

    function renderMap() {
        const slots = state.data.slots || [];
        const query = state.filters.search.trim().toUpperCase();

        const filtered = slots.filter(slot => {
            if (state.filters.floor !== "ALL" && String(slot.floor) !== state.filters.floor) return false;
            if (state.filters.type !== "ALL" && slot.type !== state.filters.type) return false;
            if (state.filters.status === "AVAILABLE" && slot.occupied) return false;
            if (state.filters.status === "OCCUPIED" && !slot.occupied) return false;
            if (query) {
                const ticket = slot.ticket;
                const matchSlot = slot.slotId.toUpperCase().includes(query);
                const matchPlate = ticket && ticket.plateNumber.toUpperCase().includes(query);
                const matchTicket = ticket && ticket.ticketId.toUpperCase().includes(query);
                if (!matchSlot && !matchPlate && !matchTicket) return false;
            }
            return true;
        });

        if (filtered.length === 0) {
            el.parkingMap.innerHTML = `<div class="empty-state">No parking slots match your current filter.</div>`;
            return;
        }

        const floors = [...new Set(filtered.map(s => s.floor))].sort((a, b) => a - b);

        el.parkingMap.innerHTML = floors.map(floor => {
            const floorSlots = filtered.filter(s => s.floor === floor);
            const allFloorSlots = slots.filter(s => s.floor === floor);
            const freeCount = allFloorSlots.filter(s => !s.occupied).length;

            const tilesHtml = floorSlots.map(slot => {
                const isSelected = state.selectedSlotId === slot.slotId && !slot.occupied;
                const classes = ["slot-tile"];
                if (slot.occupied) classes.push("occupied");
                if (isSelected) classes.push("selected");

                const ticket = slot.ticket;
                const statusText = slot.occupied && ticket
                    ? escapeHtml(ticket.plateNumber)
                    : (isSelected ? "Selected" : "Available");

                const subText = slot.occupied && ticket
                    ? `${escapeHtml(ticket.ticketId)} · ${formatDuration(ticket.durationSeconds)}`
                    : "Click to select";

                return `
                    <button type="button" class="${classes.join(" ")}" data-slot-id="${escapeHtml(slot.slotId)}">
                        <div class="slot-top">
                            <span class="slot-id">${escapeHtml(slot.slotId)}</span>
                            <span class="slot-type-tag">${escapeHtml(slot.type)}</span>
                        </div>
                        <div class="slot-status">${statusText}</div>
                        <div class="slot-sub">${subText}</div>
                    </button>
                `;
            }).join("");

            return `
                <div class="floor-section">
                    <div class="floor-header">
                        <span class="floor-title">Floor ${floor}</span>
                        <span class="floor-stats">${freeCount} / ${allFloorSlots.length} available</span>
                    </div>
                    <div class="slots-grid">${tilesHtml}</div>
                </div>
            `;
        }).join("");
    }

    function renderTables() {
        const active = state.data.activeTickets || [];
        const history = state.data.history || [];

        el.activeTabCount.textContent = active.length;
        el.historyTabCount.textContent = history.length;

        if (active.length === 0) {
            el.activeTableBody.innerHTML = `<tr><td colspan="7" class="empty-state">No vehicles currently parked.</td></tr>`;
        } else {
            el.activeTableBody.innerHTML = active.map(t => `
                <tr>
                    <td class="mono">${escapeHtml(t.ticketId)}</td>
                    <td class="mono">${escapeHtml(t.plateNumber)}</td>
                    <td>${escapeHtml(t.vehicleLabel)}</td>
                    <td>${escapeHtml(t.slotId)} (F${t.floor})</td>
                    <td>${formatTime(t.entryTime)}</td>
                    <td>${formatMoney(t.totalFee)} <span class="opt">(${formatDuration(t.durationSeconds)})</span></td>
                    <td>
                        <button type="button" class="btn btn-dark btn-xs" data-checkout="${escapeHtml(t.ticketId)}">
                            Check Out
                        </button>
                    </td>
                </tr>
            `).join("");
        }

        if (history.length === 0) {
            el.historyTableBody.innerHTML = `<tr><td colspan="7" class="empty-state">No completed check-outs yet.</td></tr>`;
        } else {
            el.historyTableBody.innerHTML = history.map(t => `
                <tr>
                    <td class="mono">${escapeHtml(t.ticketId)}</td>
                    <td class="mono">${escapeHtml(t.plateNumber)}</td>
                    <td>${escapeHtml(t.vehicleLabel)}</td>
                    <td>${escapeHtml(t.slotId)} (F${t.floor})</td>
                    <td>${formatDuration(t.durationSeconds)}</td>
                    <td>${t.billedHours} hr${t.billedHours === 1 ? "" : "s"}</td>
                    <td><strong>${formatMoney(t.totalFee)}</strong></td>
                </tr>
            `).join("");
        }
    }

    function openModal(title, bodyHtml, footerHtml) {
        el.modalTitle.textContent = title;
        el.modalBody.innerHTML = bodyHtml;
        el.modalFooter.innerHTML = footerHtml;
        el.modalOverlay.classList.remove("hidden");
    }

    function closeModal() {
        el.modalOverlay.classList.add("hidden");
    }

    function showTicketModal(ticket, isReceipt) {
        const title = isReceipt ? "Check-Out Receipt" : "Parking Ticket Issued";
        const rows = [
            ["Ticket ID", `<span class="mono">${escapeHtml(ticket.ticketId)}</span>`],
            ["License Plate", `<span class="mono">${escapeHtml(ticket.plateNumber)}</span>`],
            ["Vehicle Type", escapeHtml(ticket.vehicleLabel)],
            ["Assigned Slot", `${escapeHtml(ticket.slotId)} (Floor ${ticket.floor})`],
            ...(ticket.driverName ? [["Driver", escapeHtml(ticket.driverName)]] : []),
            ["Entry Time", formatTime(ticket.entryTime)],
            ...(isReceipt ? [
                ["Exit Time", formatTime(ticket.exitTime)],
                ["Duration", formatDuration(ticket.durationSeconds)],
                ["Billed Hours", `${ticket.billedHours} hr (${formatMoney(ticket.hourlyRate)}/hr)`]
            ] : [
                ["Rate", `${formatMoney(ticket.hourlyRate)} / hr (min 1 hr)`]
            ])
        ];

        const rowsHtml = rows
            .map(([k, v]) => `<div class="receipt-row"><span>${k}</span><strong>${v}</strong></div>`)
            .join("");

        const totalHtml = isReceipt
            ? `<div class="receipt-total"><span>Total Paid</span><span>${formatMoney(ticket.totalFee)}</span></div>`
            : "";

        openModal(
            title,
            `<div class="receipt-list">${rowsHtml}</div>${totalHtml}`,
            `<button type="button" class="btn btn-primary btn-sm" id="modalDoneBtn">Done</button>`
        );
        document.getElementById("modalDoneBtn").addEventListener("click", closeModal);
    }

    function showOccupiedSlotModal(slot) {
        const t = slot.ticket;
        if (!t) return;
        const bodyHtml = `
            <div class="receipt-list">
                <div class="receipt-row"><span>Slot</span><strong>${escapeHtml(slot.slotId)} (Floor ${slot.floor})</strong></div>
                <div class="receipt-row"><span>Ticket ID</span><strong class="mono">${escapeHtml(t.ticketId)}</strong></div>
                <div class="receipt-row"><span>License Plate</span><strong class="mono">${escapeHtml(t.plateNumber)}</strong></div>
                <div class="receipt-row"><span>Vehicle</span><strong>${escapeHtml(t.vehicleLabel)}</strong></div>
                ${t.driverName ? `<div class="receipt-row"><span>Driver</span><strong>${escapeHtml(t.driverName)}</strong></div>` : ""}
                <div class="receipt-row"><span>Parked Since</span><strong>${formatTime(t.entryTime)} (${formatDuration(t.durationSeconds)})</strong></div>
            </div>
            <div class="receipt-total"><span>Current Estimated Fee</span><span>${formatMoney(t.totalFee)}</span></div>
        `;
        const footerHtml = `
            <button type="button" class="btn btn-ghost btn-sm" id="modalCancelBtn">Close</button>
            <button type="button" class="btn btn-dark btn-sm" id="modalCheckoutBtn">Check Out &amp; Pay</button>
        `;
        openModal(`Slot ${slot.slotId} Details`, bodyHtml, footerHtml);
        document.getElementById("modalCancelBtn").addEventListener("click", closeModal);
        document.getElementById("modalCheckoutBtn").addEventListener("click", async () => {
            closeModal();
            await handleCheckout(t.ticketId);
        });
    }

    async function handleCheckout(identifier) {
        try {
            const res = await api("/api/exit", {
                method: "POST",
                body: JSON.stringify({ identifier })
            });
            state.data = res.state;
            renderAll();
            el.exitInput.value = "";
            showToast(`Checked out ${res.receipt.plateNumber} (${res.receipt.slotId}). Fee: ${formatMoney(res.receipt.totalFee)}`, "success");
            showTicketModal(res.receipt, true);
        } catch (err) {
            showToast(err.message, "error");
        }
    }

    // Event bindings
    el.vehicleSelector.addEventListener("click", (e) => {
        const btn = e.target.closest(".vehicle-btn");
        if (!btn) return;
        state.selectedVehicleType = btn.dataset.type;
        el.vehicleSelector.querySelectorAll(".vehicle-btn").forEach(b => b.classList.toggle("active", b === btn));

        if (state.selectedSlotId && state.data) {
            const slot = state.data.slots.find(s => s.slotId === state.selectedSlotId);
            if (slot && !canFit(slot.type, state.selectedVehicleType)) {
                state.selectedSlotId = null;
                showToast(`Cleared slot selection because ${state.selectedVehicleType} does not fit in ${slot.slotId}.`, "info");
                renderAll();
            }
        }
    });

    el.clearSlotBtn.addEventListener("click", () => {
        state.selectedSlotId = null;
        renderAll();
    });

    el.parkForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const plateNumber = el.plateInput.value.trim();
        const driverName = el.driverInput.value.trim();
        const preferredFloor = el.floorSelect.value ? Number(el.floorSelect.value) : null;

        try {
            const res = await api("/api/park", {
                method: "POST",
                body: JSON.stringify({
                    plateNumber,
                    vehicleType: state.selectedVehicleType,
                    driverName,
                    preferredFloor,
                    preferredSlotId: state.selectedSlotId
                })
            });
            state.data = res.state;
            state.selectedSlotId = null;
            el.parkForm.reset();
            renderAll();
            showToast(`Parked ${res.ticket.plateNumber} in slot ${res.ticket.slotId} (${res.ticket.ticketId}).`, "success");
            showTicketModal(res.ticket, false);
        } catch (err) {
            showToast(err.message, "error");
        }
    });

    el.exitForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const identifier = el.exitInput.value.trim();
        if (!identifier) return;
        await handleCheckout(identifier);
    });

    el.parkingMap.addEventListener("click", (e) => {
        const tile = e.target.closest(".slot-tile");
        if (!tile || !state.data) return;
        const slotId = tile.dataset.slotId;
        const slot = state.data.slots.find(s => s.slotId === slotId);
        if (!slot) return;

        if (slot.occupied) {
            showOccupiedSlotModal(slot);
            return;
        }

        if (!canFit(slot.type, state.selectedVehicleType)) {
            showToast(`${state.selectedVehicleType} cannot fit in ${slot.slotId} (${slot.type} slot).`, "error");
            return;
        }

        state.selectedSlotId = state.selectedSlotId === slotId ? null : slotId;
        renderAll();
    });

    el.activeTableBody.addEventListener("click", async (e) => {
        const btn = e.target.closest("[data-checkout]");
        if (!btn) return;
        await handleCheckout(btn.dataset.checkout);
    });

    document.querySelectorAll(".tab-btn").forEach(btn => {
        btn.addEventListener("click", () => {
            state.activeTab = btn.dataset.tab;
            document.querySelectorAll(".tab-btn").forEach(b => {
                const isActive = b === btn;
                b.classList.toggle("active", isActive);
                b.setAttribute("aria-selected", String(isActive));
            });
            el.activeTabPanel.classList.toggle("hidden", state.activeTab !== "active");
            el.historyTabPanel.classList.toggle("hidden", state.activeTab !== "history");
        });
    });

    el.searchInput.addEventListener("input", () => {
        state.filters.search = el.searchInput.value;
        renderMap();
    });
    el.filterFloor.addEventListener("change", () => {
        state.filters.floor = el.filterFloor.value;
        renderMap();
    });
    el.filterType.addEventListener("change", () => {
        state.filters.type = el.filterType.value;
        renderMap();
    });
    el.filterStatus.addEventListener("change", () => {
        state.filters.status = el.filterStatus.value;
        renderMap();
    });

    el.refreshBtn.addEventListener("click", loadState);

    el.resetLotBtn.addEventListener("click", () => {
        openModal(
            "Reset Parking Lot?",
            `<p>This will clear all active parked vehicles, transaction history, and revenue back to zero.</p>`,
            `
                <button type="button" class="btn btn-ghost btn-sm" id="cancelResetBtn">Cancel</button>
                <button type="button" class="btn btn-danger-outline btn-sm" id="confirmResetBtn">Reset Everything</button>
            `
        );
        document.getElementById("cancelResetBtn").addEventListener("click", closeModal);
        document.getElementById("confirmResetBtn").addEventListener("click", async () => {
            closeModal();
            try {
                const res = await api("/api/reset", { method: "POST", body: "{}" });
                state.data = res.state;
                state.selectedSlotId = null;
                renderAll();
                showToast("Parking lot has been reset.", "info");
            } catch (err) {
                showToast(err.message, "error");
            }
        });
    });

    el.modalCloseBtn.addEventListener("click", closeModal);
    el.modalOverlay.addEventListener("click", (e) => {
        if (e.target === el.modalOverlay) closeModal();
    });

    // Initial load + periodic refresh every 15s for live elapsed timers
    loadState();
    setInterval(loadState, 15000);
})();

