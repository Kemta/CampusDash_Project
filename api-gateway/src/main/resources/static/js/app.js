// Shows the page for the address (#/...) and the menu for the user's role (UC-01, step 4).
import { get, saveSession, session, user } from "./api.js";
import { button, go, h, toast } from "./ui.js";
import { login, notifications, profile, register } from "./account.js";
import * as customer from "./customer.js";
import * as staff from "./staff.js";
import * as courier from "./courier.js";
import * as admin from "./admin.js";

// role -> pages: [address, page, name in the menu, live]. The first one is the start page of the role.
// Live pages are loaded again every 10 seconds, so a new status appears by itself.
const SHARED = [["#/notifications", notifications, "Notifications", true], ["#/profile", profile, "Profile"]];
const PAGES = {
    CUSTOMER: [["#/restaurants", customer.restaurants, "Restaurants"], ["#/restaurants/:id", customer.menu],
        ["#/cart", customer.cart, "Cart"], ["#/orders", customer.orders, "My orders", true],
        ["#/orders/:id", customer.order, null, true], ...SHARED],
    RESTAURANT_STAFF: [["#/kitchen", staff.restaurantOrders, "Orders", true], ["#/menu", staff.restaurantMenu, "Menu"], ...SHARED],
    COURIER: [["#/deliveries", courier.deliveries, "Deliveries", true], ...SHARED],
    ADMIN: [["#/reports", admin.reports, "Reports"], ["#/users", admin.users, "Users"],
        ["#/manage-restaurants", admin.manageRestaurants, "Restaurants"], ["#/locations", admin.manageLocations, "Locations"],
        ["#/coupons", admin.coupons, "Coupons"], ["#/audit", admin.audit, "Audit log"], ...SHARED]
};
const VISITOR = [["#/login", login], ["#/register", register]];
const REFRESH_MS = 10_000;

const main = document.getElementById("main");
const header = document.getElementById("header");
const counts = { "#/notifications": 0, "#/cart": 0 };
let drawing = 0;        // only the newest call may change the page
let shownAddress = null;

const pages = () => user() ? PAGES[user().role] : VISITOR;

/** The page of the current address, or undefined when this role has no such page. */
function current() {
    for (const [address, page, , live] of pages()) {
        const match = location.hash.match(new RegExp("^" + address.replace(":id", "(\\d+)") + "$"));
        if (match) return { page, live, id: match[1] };
    }
}

async function draw({ quiet = false } = {}) {
    const found = current();
    if (!found) return go(pages()[0][0]);   // changes the address, which draws again
    const number = ++drawing;
    const address = location.hash;
    const moved = address !== shownAddress;
    drawHeader();
    if (moved) main.replaceChildren(h("p", { class: "muted" }, "Loading…"));
    let content;
    try {
        content = await found.page(found.id);
    } catch (error) {
        if (quiet) return;                  // keep what is there; the next refresh may work
        content = h("div", { class: "panel stack" }, h("h1", {}, "This page could not be loaded"),
            h("p", {}, error.message), h("div", {}, button("Try again", () => draw())));
    }
    if (number !== drawing) return;
    shownAddress = address;
    // an automatic refresh without changes must not take away the focus
    if (quiet && main.firstElementChild?.outerHTML === content.outerHTML) return;
    main.replaceChildren(content);
    document.title = `${content.querySelector("h1")?.textContent || "Home"} - CampusDash`;
    if (moved) { window.scrollTo(0, 0); main.focus({ preventScroll: true }); }
}

function drawHeader() {
    const me = user();
    header.replaceChildren(h("div", { class: "bar" },
        h("a", { class: "brand", href: pages()[0][0] }, h("img", { src: "favicon.svg", alt: "" }), "CampusDash"),
        me && h("nav", { "aria-label": "Main" }, pages().filter(([, , name]) => name).map(([address, , name]) =>
            h("a", { href: address, "aria-current": location.hash === address || location.hash.startsWith(address + "/") ? "page" : null },
                name, counts[address] > 0 && h("span", { class: "count" }, counts[address])))),
        me && h("div", { class: "who" }, h("span", {}, me.name), button("Log out", logOut))));
}

/** The numbers beside "Notifications" and "Cart". */
async function count() {
    if (!user()) return;
    const [notes, cart] = await Promise.all([
        get("/notifications").catch(() => null),
        user()?.role === "CUSTOMER" ? get("/cart").catch(() => null) : null]);
    if (!user()) return;
    const before = JSON.stringify(counts);
    if (notes) counts["#/notifications"] = notes.filter(note => !note.read).length;
    if (cart) counts["#/cart"] = cart.items.reduce((sum, item) => sum + item.quantity, 0);
    if (JSON.stringify(counts) !== before) drawHeader();
}

function logOut() {
    saveSession(null);
    window.dispatchEvent(new Event("session-ended"));
}

window.addEventListener("hashchange", () => { draw(); count(); });
window.addEventListener("refresh", () => { draw(); count(); });
window.addEventListener("cart-changed", count);
window.addEventListener("session-started", () => { customer.forget(); counts["#/cart"] = counts["#/notifications"] = 0; shownAddress = null; go(pages()[0][0]); });
window.addEventListener("session-ended", event => {
    if (event.detail) toast(event.detail, true);
    document.querySelectorAll("dialog").forEach(box => box.close());
    shownAddress = null;
    if (location.hash === "#/login") draw(); else go("#/login");
});

setInterval(() => {
    if (!session() || document.hidden) return;
    count();
    if (current()?.live && !document.querySelector("dialog")) draw({ quiet: true });
}, REFRESH_MS);

draw();
count();
