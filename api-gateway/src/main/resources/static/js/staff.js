// Restaurant staff pages: orders and menu of their own restaurant (UC-09 to UC-11)
import { byId, del, get, patch, post, put, user } from "./api.js";
import { button, confirm, empty, formDialog, h, head, money, refresh, statusTag, table, time, toast, yesNoTag } from "./ui.js";

const NEXT = { PLACED: ["ACCEPTED", "Accept"], ACCEPTED: ["PREPARING", "Start preparing"], PREPARING: ["READY", "Mark as ready"] };

async function heading(title) {
    const place = await get(`/restaurants/${user().restaurantId}`);
    return head(`${title}: ${place.name}`, yesNoTag(place.open, "Open", "Closed"),
        button(place.open ? "Close restaurant" : "Open restaurant", async () => {
            await patch(`/restaurants/${place.id}/${place.open ? "close" : "open"}`);
            refresh();
        }));
}

export async function restaurantOrders() {
    const [top, list, locations] = await Promise.all([heading("Orders"), get("/orders/restaurant"), get("/locations")]);
    const places = byId(locations);
    const change = async (order, status, reason) => {
        await put(`/orders/${order.id}/status`, { status, reason });
        refresh();
    };
    const card = order => h("article", { class: "panel card" },
        h("div", { class: "row between" }, h("h3", {}, `Order #${order.id}`), statusTag(order.status)),
        h("div", {}, order.items.map(item => h("p", {}, `${item.quantity} × ${item.itemName}`))),
        h("p", { class: "muted small" }, `${places.get(order.locationId)?.name || "Location " + order.locationId}, `
            + (order.scheduledTime ? `for ${time(order.scheduledTime)}` : "as soon as possible")),
        h("p", { class: "muted small" }, `Ordered ${time(order.createdAt)}, total ${money(order.total)}`),
        order.rejectionReason && h("p", { class: "small" }, `Reason: ${order.rejectionReason}`),
        NEXT[order.status] && h("div", { class: "row" },
            button(NEXT[order.status][1], () => change(order, NEXT[order.status][0]), "primary"),
            order.status === "PLACED" && button("Reject", () => formDialog(`Reject order #${order.id}`,
                [{ name: "reason", label: "Reason", maxlength: 255, hint: "The customer sees this and gets the money back" }],
                "Reject order", values => put(`/orders/${order.id}/status`, { status: "REJECTED", reason: values.reason })), "danger")));
    const group = (title, statuses, none) => {
        const members = list.filter(order => statuses.includes(order.status));
        return h("section", { class: "stack" }, h("h2", {}, `${title} (${members.length})`),
            members.length ? h("div", { class: "grid" }, members.map(card)) : h("p", { class: "muted" }, none));
    };
    return h("div", { class: "page" }, top,
        list.length === 0 && empty("No orders yet. New orders appear here by themselves."),
        list.length > 0 && [
            group("New", ["PLACED"], "No new orders."),
            group("In the kitchen", ["ACCEPTED", "PREPARING"], "Nothing to prepare."),
            group("Ready or on the way", ["READY", "OUT_FOR_DELIVERY"], "Nothing is waiting for a courier."),
            group("Finished", ["DELIVERED", "REJECTED", "CANCELLED"], "No finished orders yet.")]);
}

export async function restaurantMenu() {
    const path = `/restaurants/${user().restaurantId}/menu`;
    const [top, items] = await Promise.all([heading("Menu"), get(path)]);
    const fields = (item = {}) => [
        { name: "name", label: "Name", value: item.name, maxlength: 255 },
        { name: "category", label: "Category", value: item.category, optional: true, maxlength: 255 },
        { name: "price", label: "Price", type: "number", min: "0.01", max: "99999999.99", step: "0.01", value: item.price }];
    return h("div", { class: "page" }, top,
        h("div", {}, button("Add item", () => formDialog("Add item", fields(), "Add item",
            values => post(path, { ...values, available: true })), "primary")),
        items.length === 0 ? empty("The menu is empty. Add the first item.")
            : table(["Item", "Category", "Price", "Available", "Actions"], items.map(item => [
                item.name, item.category || "", h("td", { class: "num" }, money(item.price)),
                yesNoTag(item.available, "Available", "Not available"),
                h("div", { class: "row" },
                    button(item.available ? "Mark unavailable" : "Mark available", async () => {
                        await patch(`${path}/${item.id}/availability`, { available: !item.available });
                        refresh();
                    }),
                    button("Edit", () => formDialog(`Edit ${item.name}`, fields(item), "Save changes",
                        values => put(`${path}/${item.id}`, { ...values, available: item.available }))),
                    button("Remove", () => confirm(`Remove ${item.name}?`, "It disappears from the menu.", "Remove item", async () => {
                        await del(`${path}/${item.id}`);
                        toast(`${item.name} is removed.`);
                        refresh();
                    }), "danger"))])));
}
