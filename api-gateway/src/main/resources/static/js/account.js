// Pages for every role: login, registration, notifications and profile (UC-01, FR-04, FR-30)
import { get, post, put, saveSession, session } from "./api.js";
import { button, empty, form, h, head, refresh, time, toast, words } from "./ui.js";

const CAMPUS_ID = { name: "campusId", label: "Campus ID", autocomplete: "username" };

async function logIn(campusId, password) {
    const { token, user } = await post("/auth/login", { campusId, password });
    saveSession({ token, user });
    window.dispatchEvent(new Event("session-started"));
}

export function login() {
    return h("div", { class: "panel narrow stack" },
        h("h1", {}, "Log in"),
        h("p", { class: "muted" }, "Order food on campus and follow it to your door."),
        form([CAMPUS_ID, { name: "password", label: "Password", type: "password", autocomplete: "current-password" }],
            "Log in", values => logIn(values.campusId, values.password)),
        h("p", {}, "New here? ", h("a", { href: "#/register" }, "Create an account")));
}

export function register() {
    return h("div", { class: "panel narrow stack" },
        h("h1", {}, "Create an account"),
        form([
            { ...CAMPUS_ID, pattern: "[A-Za-z0-9]{4,20}", title: "4 to 20 letters and digits", hint: "4 to 20 letters and digits" },
            { name: "name", label: "Name", maxlength: 100, autocomplete: "name" },
            { name: "email", label: "Email", type: "email", maxlength: 150, autocomplete: "email" },
            { name: "password", label: "Password", type: "password", minlength: 8, maxlength: 72, hint: "At least 8 characters", autocomplete: "new-password" },
            { name: "customerType", label: "I am", options: [["STUDENT", "a student"], ["STAFF", "university staff"]] }
        ], "Create account", async values => {
            await post("/auth/register", values);
            await logIn(values.campusId, values.password);
        }),
        h("p", {}, "Already registered? ", h("a", { href: "#/login" }, "Log in")));
}

export async function notifications() {
    const list = await get("/notifications");
    const unread = list.filter(note => !note.read);
    const read = async notes => {
        for (const note of notes) await put(`/notifications/${note.id}/read`);
        refresh();
    };
    return h("div", { class: "page" },
        head("Notifications", unread.length > 1 && button("Mark all as read", () => read(unread))),
        list.length === 0 ? empty("No notifications yet. You will see every change of your orders here.")
            : h("div", { class: "panel" }, list.map(note =>
                h("div", { class: note.read ? "item" : "item unread" },
                    h("div", {}, h("p", {}, note.message), h("p", { class: "muted small" }, time(note.sentAt))),
                    !note.read && button("Mark as read", () => read([note]))))));
}

export async function profile() {
    const me = await get("/users/me");
    return h("div", { class: "page" },
        head("Profile"),
        h("p", {}, `${me.campusId}, ${words(me.role).toLowerCase()}`, me.customerType && ` (${words(me.customerType).toLowerCase()})`),
        h("div", { class: "grid" },
            h("section", { class: "panel stack" }, h("h2", {}, "Name and email"),
                form([
                    { name: "name", label: "Name", value: me.name, maxlength: 100, autocomplete: "name" },
                    { name: "email", label: "Email", type: "email", value: me.email, maxlength: 150, autocomplete: "email" }
                ], "Save changes", async values => {
                    const user = await put("/users/me", values);
                    saveSession({ ...session(), user });
                    toast("Changes saved.");
                    refresh();
                })),
            h("section", { class: "panel stack" }, h("h2", {}, "Password"),
                form([
                    { name: "currentPassword", label: "Current password", type: "password", autocomplete: "current-password" },
                    { name: "newPassword", label: "New password", type: "password", minlength: 8, maxlength: 72, hint: "At least 8 characters", autocomplete: "new-password" }
                ], "Change password", async values => {
                    await put("/users/me/password", values);
                    toast("Password changed.");
                    refresh();
                }))));
}
