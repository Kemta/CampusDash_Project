// Admin pages: reports, users, restaurants, locations, coupons and discounts, audit log (UC-14 to UC-16)
import { byId, del, get, patch, post, put, user } from "./api.js";
import { button, confirm, empty, form, formDialog, h, head, money, refresh, table, time, toast, words, yesNoTag } from "./ui.js";

export async function reports() {
    const [report, restaurants] = await Promise.all([get("/admin/orders/reports"), get("/restaurants")]);
    const names = byId(restaurants);
    const hours = Object.entries(report.ordersPerHour);
    const peak = Math.max(0, ...hours.map(([, count]) => count));
    const stat = (label, value) => h("div", { class: "panel stat" }, h("span", { class: "muted" }, label), h("strong", {}, value));
    const count = value => h("td", { class: "num" }, value);
    return h("div", { class: "page" }, head("Reports"),
        h("div", { class: "grid" }, stat("Orders", report.totalOrders), stat("Delivered", report.deliveredOrders),
            stat("Revenue", money(report.revenue))),
        report.totalOrders === 0 ? empty("The first order will show up here.") : h("div", { class: "split" },
            h("section", { class: "stack" }, h("h2", {}, "Orders per restaurant"),
                table(["Restaurant", "Orders"], Object.entries(report.ordersPerRestaurant).map(([id, orders]) =>
                    [names.get(Number(id))?.name || `Restaurant ${id}`, count(orders)]))),
            h("section", { class: "stack" }, h("h2", {}, "Orders per hour"),
                table(["Hour", "Orders", ""], hours.map(([hour, orders]) =>
                    [`${hour.padStart(2, "0")}:00`, count(orders), orders === peak && h("span", { class: "tag busy" }, "Peak")])))));
}

const ROLES = ["CUSTOMER", "RESTAURANT_STAFF", "COURIER", "ADMIN"].map(role => [role, words(role)]);
let roleFilter = "";

export async function users() {
    const [list, restaurants] = await Promise.all([get("/admin/users" + (roleFilter ? `?role=${roleFilter}` : "")), get("/restaurants")]);
    const names = byId(restaurants);
    const roleFields = (person = {}) => [
        { name: "role", label: "Role", options: ROLES, value: person.role },
        { name: "customerType", label: "Customer type", options: [["STUDENT", "Student"], ["STAFF", "University staff"]], value: person.customerType },
        { name: "restaurantId", label: "Restaurant", options: restaurants.map(r => [r.id, r.name]), value: person.restaurantId }];
    const roleOptions = {
        onChange: (values, show) => {
            show("customerType", values.role === "CUSTOMER");
            show("restaurantId", values.role === "RESTAURANT_STAFF");
        }
    };
    const body = values => ({ ...values, restaurantId: values.restaurantId && Number(values.restaurantId) });
    const filter = h("select", { "aria-label": "Show role", onchange: event => { roleFilter = event.target.value; refresh(); } },
        h("option", { value: "" }, "All roles"), ROLES.map(([role, label]) => h("option", { value: role }, label)));
    filter.value = roleFilter;
    return h("div", { class: "page" },
        head("Users", h("div", {}, filter), button("Add user", () => formDialog("Add user", [
            { name: "campusId", label: "Campus ID", pattern: "[A-Za-z0-9]{4,20}", title: "4 to 20 letters and digits", hint: "4 to 20 letters and digits" },
            { name: "name", label: "Name", maxlength: 100 },
            { name: "email", label: "Email", type: "email", maxlength: 150 },
            { name: "password", label: "Password", type: "password", minlength: 8, maxlength: 72, hint: "At least 8 characters", autocomplete: "new-password" },
            ...roleFields()
        ], "Add user", values => post("/admin/users", body(values)), roleOptions), "primary")),
        list.length === 0 ? empty("No user has this role.") : table(["Campus ID", "Name", "Role", "Status", "Actions"], list.map(person => [
            person.campusId,
            h("div", {}, person.name, h("p", { class: "muted small" }, person.email)),
            h("div", {}, words(person.role), h("p", { class: "muted small" }, words(person.customerType)
                || (person.restaurantId && (names.get(person.restaurantId)?.name || `Restaurant ${person.restaurantId}`)) || "")),
            yesNoTag(person.active, "Active", "Deactivated"),
            person.id === user().id ? h("span", { class: "muted small" }, "Your account") : h("div", { class: "row" },
                button("Change role", () => formDialog(`Role of ${person.name}`, roleFields(person), "Save role",
                    values => put(`/admin/users/${person.id}/role`, body(values)), roleOptions)),
                button(person.active ? "Deactivate" : "Activate", async () => {
                    await put(`/admin/users/${person.id}/status`, {
                        active: !person.active
                    });
                    refresh();
                }, person.active ? "danger" : ""),

                button("Delete", () => confirm(
                    `Delete ${person.name}?`,
                    "This account will be removed and cannot be reactivated from the dashboard.",
                    "Delete",
                    async () => {
                        await del(`/admin/users/${person.id}`);
                        toast(`${person.name} has been deleted.`);
                        refresh();
                    }
                ), "danger"))])));
}

export async function manageRestaurants() {
    const list = await get("/restaurants");

    const fields = (place = {}) => [
        {
            name: "name",
            label: "Name",
            value: place.name,
            maxlength: 255
        },
        {
            name: "description",
            label: "Description",
            value: place.description,
            optional: true,
            maxlength: 255
        },
        {
            name: "location",
            label: "Where on campus",
            value: place.location,
            optional: true,
            maxlength: 255
        }
    ];

    return h("div", { class: "page" },

        head("Restaurants",
            button("Add restaurant", () =>
                formDialog(
                    "Add restaurant",
                    fields(),
                    "Add restaurant",
                    values => post("/restaurants", values)
                ), "primary")
        ),

        h("p", { class: "muted" },
            "Administrators can open, close and manage restaurants."
        ),

        list.length === 0
            ? empty("There are no restaurants yet.")
            : table(
                ["Restaurant", "Where", "Now", "Actions"],

                list.map(place => [

                    h("div", {},
                        place.name,
                        h("p", { class: "muted small" },
                            place.description || "")
                    ),

                    place.location || "",

                    yesNoTag(place.open, "Open", "Closed"),

                    h("div", { class: "row" },

                        // Open or close restaurant
                        button(
                            place.open ? "Close" : "Open",
                            async () => {
                                const action = place.open
                                    ? "close"
                                    : "open";

                                await patch(
                                    `/restaurants/${place.id}/${action}`
                                );

                                toast(
                                    `${place.name} has been ${
                                        place.open ? "closed" : "opened"
                                    }.`
                                );

                                refresh();
                            },
                            place.open ? "" : "primary"
                        ),

                        // Edit restaurant
                        button("Edit", () =>
                            formDialog(
                                `Edit ${place.name}`,
                                fields(place),
                                "Save changes",
                                values => put(
                                    `/restaurants/${place.id}`,
                                    {
                                        ...values,
                                        location: values.location ?? ""
                                    }
                                )
                            )
                        ),

                        // Deactivate restaurant
                        button("Deactivate", () =>
                            confirm(
                                `Deactivate ${place.name}?`,
                                "It closes and disappears from the list. It cannot be activated again here.",
                                "Deactivate",
                                async () => {
                                    await del(
                                        `/restaurants/${place.id}`
                                    );

                                    toast(`${place.name} is deactivated.`);
                                    refresh();
                                }
                            ), "danger"
                        )
                    )
                ])
            )
    );
}

const LOCATION_TYPES = ["FACULTY_BUILDING", "LECTURE_HALL", "LIBRARY", "DORMITORY", "OTHER"].map(type => [type, words(type)]);

export async function manageLocations() {
    const list = await get("/locations");
    const fields = (place = {}) => [
        { name: "name", label: "Name", value: place.name, maxlength: 100 },
        { name: "type", label: "Type", options: LOCATION_TYPES, value: place.type }];
    return h("div", { class: "page" },
        head("Delivery locations", button("Add location", () => formDialog("Add location", fields(), "Add location",
            values => post("/locations", { ...values, active: true })), "primary")),
        list.length === 0 ? empty("Customers cannot order until there is a location.") : table(["Location", "Type", "Status", "Actions"], list.map(place => [
            place.name, words(place.type), yesNoTag(place.active, "In use", "Not in use"),
            h("div", { class: "row" },
                button("Edit", () => formDialog(`Edit ${place.name}`, fields(place), "Save changes",
                    values => put(`/locations/${place.id}`, { ...values, active: place.active }))),
                button(place.active ? "Take out of use" : "Use again", async () => {
                    await put(`/locations/${place.id}`, { name: place.name, type: place.type, active: !place.active });
                    refresh();
                }, place.active ? "danger" : ""))])));
}

export async function coupons() {
    const [list, rules] = await Promise.all([get("/coupons"), get("/discount-rules")]);
    return h("div", { class: "page" },
        head("Coupons and discounts", button("Add coupon", () => formDialog("Add coupon", [
            { name: "code", label: "Code", maxlength: 255 },
            { name: "percent", label: "Discount in percent", type: "number", min: 1, max: 100, step: "0.01" },
            { name: "expiresAt", label: "Valid until", type: "datetime-local", optional: true, hint: "Leave empty for no end date" }
        ], "Add coupon", values => post("/coupons", values)), "primary")),
        h("section", { class: "panel stack" }, h("h2", {}, "Discount rules"),
            form([
                { name: "studentPercent", label: "Student discount in percent", type: "number", min: 0, max: 100, step: "0.01", value: rules.studentPercent },
                { name: "deliveryFee", label: "Delivery fee", type: "number", min: 0, max: "999999.99", step: "0.01", value: rules.deliveryFee }
            ], "Save rules", async values => {
                await put("/discount-rules", values);
                toast("The rules apply to new orders.");
                refresh();
            }, { inline: true })),
        list.length === 0 ? empty("There are no coupons yet.") : table(["Code", "Discount", "Valid until", "Status", "Actions"], list.map(coupon => [
            coupon.code, `${Number(coupon.percent)}%`, time(coupon.expiresAt) || "No end date",
            yesNoTag(coupon.status === "ACTIVE", "Active", "Expired"),
            button(coupon.status === "ACTIVE" ? "Expire" : "Activate", async () => {
                await patch(`/coupons/${encodeURIComponent(coupon.code)}/${coupon.status === "ACTIVE" ? "expire" : "activate"}`);
                refresh();
            }, coupon.status === "ACTIVE" ? "danger" : "")])));
}

// each service has its own audit log
const LOGS = [["", "Orders"], ["/users", "Users"], ["/restaurants", "Restaurants and menus"], ["/payments", "Coupons and discounts"], ["/locations", "Locations"]];
let log = "";

export async function audit() {
    const list = await get("/admin/audit" + log);
    const choice = h("select", { "aria-label": "Audit log", onchange: event => { log = event.target.value; refresh(); } },
        LOGS.map(([path, label]) => h("option", { value: path }, label)));
    choice.value = log;
    return h("div", { class: "page" }, head("Audit log", h("div", {}, choice)),
        list.length === 0 ? empty("Nothing has been changed yet.") : table(["When", "Who", "Action", "About", "Before", "After"], list.map(entry => [
            time(entry.timestamp || entry.occurredAt), `User ${entry.actorId}`, words(entry.action),
            entry.orderId ? `Order #${entry.orderId}` : `${words(entry.targetType)} ${entry.targetId || ""}`,
            h("td", { class: "values" }, entry.oldValue || ""), h("td", { class: "values" }, entry.newValue || "")])));
}
