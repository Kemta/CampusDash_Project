// Small building blocks for the pages. Text is always added as text, never as HTML.
import { post } from "./api.js";

/** h("p", { class: "muted" }, "text", child, ...) creates an element. */
export function h(tag, attributes = {}, ...children) {
    const element = document.createElement(tag);
    for (const [name, value] of Object.entries(attributes || {})) {
        if (value === null || value === undefined || value === false) continue;
        if (name.startsWith("on")) element.addEventListener(name.slice(2), value);
        else if (name === "value") element.value = value;
        else element.setAttribute(name, value === true ? "" : value);
    }
    element.append(...children.flat(Infinity).filter(c => c !== null && c !== undefined && c !== false));
    return element;
}

export const go = hash => { location.hash = hash; };
export const refresh = () => window.dispatchEvent(new Event("refresh"));

export const money = value => Number(value ?? 0).toLocaleString("en", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
export const time = value => value ? new Date(value).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" }) : "";
/** FACULTY_BUILDING -> Faculty building */
export const words = value => value ? (value[0] + value.slice(1).toLowerCase()).replaceAll("_", " ") : "";

export function toast(message, bad = false) {
    const note = h("div", { class: bad ? "toast bad" : "toast" }, message);
    document.getElementById("toasts").append(note);
    setTimeout(() => note.remove(), bad ? 7000 : 4000);
}

export function showError(error) {
    if (error.unpaidOrder) return askToRetryPayment(error);
    toast(error.message, true);
}

/** Runs an action once: the button is disabled until it has finished. */
export function button(label, action, kind = "", attributes = {}) {
    return h("button", {
        type: "button", class: kind, ...attributes,
        onclick: async event => {
            const target = event.currentTarget;
            target.disabled = true;
            try { await action(); } catch (error) { showError(error); } finally { target.disabled = false; }
        }
    }, label);
}

/**
 * fields: { name, label, type, value, options, hint, optional, ...html attributes }
 * onSubmit gets the values by name; empty optional fields are null.
 */
export function form(fields, submitLabel, onSubmit, { inline = false, onChange } = {}) {
    const alert = h("p", { class: "alert", role: "alert", hidden: true });
    const inputs = {};
    const labels = {};
    for (const { name, label, type = "text", value, options, hint, optional, ...rest } of fields) {
        const attributes = { name, required: !optional, ...rest };
        inputs[name] = options
            ? h("select", attributes, options.map(([key, text]) => h("option", { value: key }, text)))
            : h("input", { type, ...attributes });
        if (value !== undefined && value !== null) inputs[name].value = value;
        labels[name] = h("label", {}, label, inputs[name], hint && h("small", {}, hint));
    }
    const submit = h("button", { class: "primary" }, submitLabel);
    const values = () => Object.fromEntries(Object.entries(inputs).map(([name, input]) => {
        const text = input.type === "password" ? input.value : input.value.trim();
        if (input.disabled || text === "") return [name, null];
        return [name, input.type === "number" ? Number(text) : text];
    }));
    const element = h("form", {
        class: inline ? "inline" : "",
        onsubmit: async event => {
            event.preventDefault();
            alert.hidden = true;
            submit.disabled = true;
            try {
                await onSubmit(values());
            } catch (error) {
                alert.textContent = error.message;
                alert.hidden = false;
            } finally {
                submit.disabled = false;
            }
        }
    }, Object.values(labels), submit, alert);
    if (onChange) {
        // a hidden field is also disabled, so the browser does not ask for it
        const show = (name, visible) => { labels[name].hidden = !visible; inputs[name].disabled = !visible; };
        element.addEventListener("change", () => onChange(values(), show));
        onChange(values(), show);
    }
    return element;
}

export function dialog(title, content) {
    const box = h("dialog", { "aria-label": title, onclose: () => box.remove() },
        h("div", { class: "stack" },
            h("div", { class: "row between" }, h("h2", {}, title), button("Close", () => box.close())),
            content));
    document.body.append(box);
    box.showModal();
    return box;
}

/** A form in a dialog that closes and reloads the page when it succeeds. */
export function formDialog(title, fields, submitLabel, onSubmit, options) {
    const box = dialog(title, form(fields, submitLabel, async values => {
        await onSubmit(values);
        box.close();
        refresh();
    }, options));
}

export function confirm(title, text, label, action) {
    const box = dialog(title, h("div", { class: "stack" }, h("p", {}, text),
        h("div", { class: "row" }, button(label, async () => { await action(); box.close(); }, "danger"))));
}

function askToRetryPayment(error) {
    const id = error.unpaidOrder;
    const box = dialog("Payment not finished", h("div", { class: "stack" },
        h("p", {}, `It is not certain that order #${id} was paid. Retry its payment before you change your cart or `
            + "order again. You will not be charged twice."),
        h("div", { class: "row" }, button("Retry payment", async () => {
            try {
                await post(`/orders/${id}/retry-payment`);
                box.close();
                toast(`Order #${id} is paid.`);
                go(`#/orders/${id}`);
            } catch (failure) {
                if (!failure.unpaidOrder) box.close();
                toast(failure.unpaidOrder ? "The payment still does not work. Try again in a moment." : failure.message, true);
            }
        }, "primary"))));
}

export const head = (title, ...right) => h("div", { class: "head" }, h("h1", {}, title), h("div", { class: "row" }, right));
export const empty = (...content) => h("div", { class: "panel empty" }, content);

export function table(columns, rows) {
    return h("div", { class: "panel scroll" }, h("table", {},
        h("thead", {}, h("tr", {}, columns.map(column =>
            h("th", { scope: "col", class: ["Orders", "Price"].includes(column) ? "num" : null }, column)))),
        h("tbody", {}, rows.map(cells => h("tr", {}, cells.map(cell =>
            cell?.tagName === "TD" ? cell : h("td", {}, cell)))))));
}

const STATUS_KIND = {
    PLACED: "busy", ACCEPTED: "busy", PREPARING: "busy", READY: "busy", OUT_FOR_DELIVERY: "busy",
    DELIVERED: "good", REJECTED: "bad", CANCELLED: "bad"
};
export const statusTag = status => h("span", { class: "tag " + (STATUS_KIND[status] || "") }, words(status));
export const yesNoTag = (yes, yesText, noText) => h("span", { class: yes ? "tag good" : "tag bad" }, yes ? yesText : noText);
