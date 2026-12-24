// Customer pages: restaurants, menu, cart and checkout, orders (UC-02 to UC-08)
import { byId, del, get, post, put } from "./api.js";
import { button, confirm, dialog, empty, form, go, h, head, money, refresh, showError, statusTag, time, toast, yesNoTag } from "./ui.js";

export async function restaurants() {
    const list = await get("/restaurants");
    return h("div", { class: "page" },
        head("Restaurants"),
        list.length === 0 ? empty("There are no restaurants yet.")
            : h("div", { class: "grid" }, list.map(place =>
                h("a", { class: "panel card", href: `#/restaurants/${place.id}` },
                    h("div", { class: "row between" }, h("h2", {}, place.name), yesNoTag(place.open, "Open", "Closed")),
                    place.description && h("p", {}, place.description),
                    place.location && h("p", { class: "muted small" }, place.location)))));
}

// the filter of the menu page, kept while items are added
let filter = { restaurant: null, search: "", category: "" };

export async function menu(id) {
    if (filter.restaurant !== id) filter = { restaurant: id, search: "", category: "" };
    const query = new URLSearchParams();
    if (filter.search) query.set("search", filter.search);
    if (filter.category) query.set("category", filter.category);
    const [place, all, items] = await Promise.all([
        get(`/restaurants/${id}`), get(`/restaurants/${id}/menu`), get(`/restaurants/${id}/menu?${query}`)]);
    const categories = [...new Set(all.map(item => item.category).filter(Boolean))].sort();

    return h("div", { class: "page" },
        h("a", { href: "#/restaurants" }, "All restaurants"),
        head(place.name, yesNoTag(place.open, "Open", "Closed")),
        !place.open && h("p", { class: "note" }, "This restaurant is closed. You can look at the menu, but not order now."),
        h("div", { class: "panel" }, form([
            { name: "search", label: "Search the menu", type: "search", value: filter.search, optional: true },
            { name: "category", label: "Category", value: filter.category, optional: true, options: [["", "All"], ...categories.map(c => [c, c])] }
        ], "Show", values => {
            filter = { restaurant: id, search: values.search || "", category: values.category || "" };
            refresh();
        }, { inline: true })),
        items.length === 0 ? empty(all.length ? "Nothing on the menu matches your search." : "The menu is still empty.")
            : h("div", { class: "grid" }, items.map(item =>
                h("article", { class: "panel card" },
                    h("div", { class: "row between" }, h("h2", {}, item.name), h("strong", { class: "num" }, money(item.price))),
                    h("p", { class: "muted small" }, item.category || ""),
                    item.available
                        ? h("div", {}, button("Add to cart", async () => {
                            await post("/cart/items", { restaurantId: Number(id), menuItemId: item.id, quantity: 1 });
                            toast(`${item.name} added to your cart.`);
                            window.dispatchEvent(new Event("cart-changed"));
                        }, "primary", { disabled: !place.open, "aria-label": `Add ${item.name} to cart` }))
                        : h("div", {}, yesNoTag(false, "", "Not available"))))));
}

// what the customer has filled in, kept while quantities change
let checkout = { couponCode: null, locationId: null, scheduledTime: null };

/** For the next user of this browser tab. */
export function forget() {
    checkout = { couponCode: null, locationId: null, scheduledTime: null };
}

export async function cart() {
    const content = await get("/cart");
    if (content.items.length === 0) {
        return h("div", { class: "page" }, head("Cart"),
            empty(h("p", {}, "Your cart is empty."), h("p", {}, h("a", { href: "#/restaurants" }, "Choose a restaurant"))));
    }
    const couponQuery = checkout.couponCode ? "?couponCode=" + encodeURIComponent(checkout.couponCode) : "";
    let problem = null;
    const [items, locations, quote] = await Promise.all([
        get(`/restaurants/${content.restaurantId}/menu`).catch(() => []),
        get("/locations"),
        get("/cart/quote" + couponQuery).catch(error => { problem = error; return null; })]);
    const known = byId(items);
    const change = async (item, quantity) => {
        if (quantity < 1) await del(`/cart/items/${item.menuItemId}`);
        else await put(`/cart/items/${item.menuItemId}`, { quantity });
        window.dispatchEvent(new Event("cart-changed"));
        refresh();
    };
    const placeOrder = async values => {
        checkout = { ...checkout, ...values };
        try {
            const order = await post("/orders", { ...checkout, locationId: Number(checkout.locationId) });
            checkout = { couponCode: null, locationId: null, scheduledTime: null };
            window.dispatchEvent(new Event("cart-changed"));
            toast(`Order #${order.id} is placed.`);
            go(`#/orders/${order.id}`);
        } catch (error) {
            if (error.unpaidOrder) showError(error);
            else throw error;
        }
    };

    return h("div", { class: "page" }, head("Cart"),
        h("div", { class: "split" },
            h("section", { class: "panel" }, content.items.map(item => {
                const details = known.get(item.menuItemId);
                const name = details?.name || `Item ${item.menuItemId}`;
                return h("div", { class: "item" },
                    h("div", {}, h("h3", {}, name),
                        details && h("p", { class: "muted small" }, money(details.price) + " each"),
                        details && !details.available && yesNoTag(false, "", "Not available"),
                        items.length > 0 && !details && yesNoTag(false, "", "No longer on the menu")),
                    h("div", { class: "row" },
                        h("div", { class: "qty" },
                            button("−", () => change(item, item.quantity - 1), "", { "aria-label": `One ${name} less` }),
                            h("span", { class: "num" }, item.quantity),
                            button("+", () => change(item, item.quantity + 1), "", { "aria-label": `One more ${name}`, disabled: item.quantity >= 100 })),
                        button("Remove", () => change(item, 0), "danger", { "aria-label": `Remove ${name}` })));
            })),
            h("section", { class: "panel stack" },
                h("h2", {}, "Checkout"),
                form([{ name: "couponCode", label: "Coupon code", value: checkout.couponCode, optional: true }], "Apply",
                    values => { checkout.couponCode = values.couponCode; refresh(); }, { inline: true }),
                problem && h("p", { class: "alert", role: "alert" }, problem.message
                    + (problem.status === 409 ? " Change your cart to continue." : "")),
                quote && summary(quote),
                quote?.message && h("p", { class: "note small" }, quote.message),
                quote && form([
                    { name: "locationId", label: "Deliver to", value: checkout.locationId ?? "",
                        options: [["", "Choose a place"], ...locations.filter(l => l.active).map(l => [l.id, l.name])] },
                    { name: "scheduledTime", label: "Delivery time", type: "datetime-local", optional: true,
                        value: checkout.scheduledTime, hint: "Leave empty for as soon as possible" }
                ], `Pay ${money(quote.total)} and order`, placeOrder,
                { onChange: values => { checkout = { ...checkout, ...values }; } }))));
}

const summary = priced => h("dl", { class: "sum" },
    h("dt", {}, "Subtotal"), h("dd", { class: "num" }, money(priced.subtotal)),
    h("dt", {}, "Discount"), h("dd", { class: "num" }, "−" + money(priced.discount)),
    h("dt", {}, "Delivery"), h("dd", { class: "num" }, money(priced.deliveryFee)),
    h("dt", { class: "total" }, "Total"), h("dd", { class: "num total" }, money(priced.total)));

export async function orders() {
    const [list, places] = await Promise.all([get("/orders/history"), get("/restaurants")]);
    const names = byId(places);
    return h("div", { class: "page" }, head("My orders"),
        list.length === 0 ? empty("You have not ordered yet.")
            : h("div", { class: "stack" }, list.map(order =>
                h("a", { class: "panel card", href: `#/orders/${order.id}` },
                    h("div", { class: "row between" },
                        h("h2", {}, `Order #${order.id}`), statusTag(order.status)),
                    h("div", { class: "row between" },
                        h("p", {}, `${names.get(order.restaurantId)?.name || "Restaurant " + order.restaurantId}: `
                            + order.items.map(item => `${item.quantity} × ${item.itemName}`).join(", ")),
                        h("strong", { class: "num" }, money(order.total))),
                    h("p", { class: "muted small" }, time(order.createdAt))))));
}

const STOPS = [["PLACED", "Placed"], ["ACCEPTED", "Accepted"], ["PREPARING", "Preparing"], ["READY", "Ready"],
    ["OUT_FOR_DELIVERY", "On the way"], ["DELIVERED", "Delivered"]];

export async function order(id) {
    const [data, locations] = await Promise.all([get(`/orders/${id}`), get("/locations")]);
    const restaurant = await get(`/restaurants/${data.restaurantId}`).catch(() => null);
    const at = STOPS.findIndex(([status]) => status === data.status);
    return h("div", { class: "page" },
        h("a", { href: "#/orders" }, "All orders"),
        head(`Order #${data.id}`, statusTag(data.status)),
        at >= 0 && h("section", { class: "panel" }, h("ol", { class: "route", "aria-label": "Progress of the order" },
            STOPS.map(([, label], index) => h("li", {
                class: index < at || data.status === "DELIVERED" ? "done" : index === at ? "now" : "",
                "aria-current": index === at ? "step" : null
            }, label)))),
        data.status === "REJECTED" && h("p", { class: "alert" }, `The restaurant rejected this order: ${data.rejectionReason || "no reason given"}. Your payment is refunded.`),
        data.status === "CANCELLED" && h("p", { class: "note" }, "You cancelled this order. Your payment is refunded."),
        h("div", { class: "split" },
            h("section", { class: "panel" }, h("h2", {}, restaurant?.name || "Items"),
                data.items.map(item => h("div", { class: "item" },
                    h("span", {}, `${item.quantity} × ${item.itemName}`),
                    h("span", { class: "num" }, money(item.unitPrice * item.quantity))))),
            h("section", { class: "panel stack" },
                h("p", {}, "Deliver to ", h("strong", {}, byId(locations).get(data.locationId)?.name || `location ${data.locationId}`)),
                h("p", { class: "muted small" }, data.scheduledTime ? `For ${time(data.scheduledTime)}` : "As soon as possible",
                    `, ordered ${time(data.createdAt)}`),
                summary(data),
                h("div", { class: "row" },
                    button("Show receipt", async () => receipt(await get(`/payments/${id}/receipt`))),
                    ["PLACED", "ACCEPTED"].includes(data.status) && button("Cancel order", () =>
                        confirm(`Cancel order #${id}?`, "The restaurant stops working on it and your payment is refunded.", "Cancel order", async () => {
                            await post(`/orders/${id}/cancel`);
                            toast(`Order #${id} is cancelled.`);
                            refresh();
                        }), "danger")))));
}

function receipt(paid) {
    dialog(`Receipt for order #${paid.orderId}`, h("dl", { class: "sum" },
        h("dt", {}, "Status"), h("dd", {}, paid.status[0] + paid.status.slice(1).toLowerCase()),
        h("dt", {}, "Paid"), h("dd", {}, time(paid.paidAt)),
        paid.refundedAt && [h("dt", {}, "Refunded"), h("dd", {}, time(paid.refundedAt))],
        h("dt", { class: "total" }, "Amount"), h("dd", { class: "num total" }, money(paid.amount)),
        h("dt", { class: "small muted" }, "Payment number"), h("dd", { class: "small muted values" }, paid.paymentId || "")));
}
