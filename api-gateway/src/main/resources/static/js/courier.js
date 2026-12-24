// Courier page: available requests and the courier's own deliveries (UC-12, UC-13)
import { byId, get, post, put } from "./api.js";
import { button, empty, h, head, refresh, time, toast } from "./ui.js";

export async function deliveries() {
    const [available, restaurants, accepted] = await Promise.all([
        get("/deliveries/available"), get("/restaurants"), get("/deliveries/mine")]);
    const names = byId(restaurants);
    const card = (delivery, action) => {
        const from = names.get(delivery.restaurantId);
        return h("article", { class: "panel card" },
            h("h3", {}, `Order #${delivery.orderId}`),
            h("p", {}, "From ", h("strong", {}, from?.name || `restaurant ${delivery.restaurantId}`), from?.location && `, ${from.location}`),
            h("p", {}, "To ", h("strong", {}, delivery.location.name)),
            h("p", { class: "muted small" }, delivery.scheduledTime ? `For ${time(delivery.scheduledTime)}` : "As soon as possible"),
            h("div", {}, action));
    };
    return h("div", { class: "page" }, head("Deliveries"),
        accepted.length > 0 && h("section", { class: "stack" }, h("h2", {}, "On the way with you"),
            h("div", { class: "grid" }, accepted.map(delivery => card(delivery, button("Mark as delivered", async () => {
                await put(`/deliveries/${delivery.id}/status`, { status: "DELIVERED" });
                toast(`Order #${delivery.orderId} is delivered.`);
                refresh();
            }, "primary"))))),
        h("section", { class: "stack" }, h("h2", {}, "Available"),
            available.length === 0 ? empty("No order is waiting for a courier. New requests appear here by themselves.")
                : h("div", { class: "grid" }, available.map(delivery => card(delivery, button("Accept delivery", async () => {
                    try {
                        await post(`/deliveries/${delivery.id}/accept`);
                        toast(`Order #${delivery.orderId} is yours.`);
                    } finally {
                        refresh();   // also when another courier was first
                    }
                }, "primary"))))));
}
