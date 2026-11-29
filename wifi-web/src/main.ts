import { mount } from "svelte";
import App from "./App.svelte";
import { theme } from "./stores/theme";
import { APP_ICON } from "./lib/icon";
import "./app.css";

theme.init();

// The single-file build ships no static assets, so wire the favicon at runtime.
const favicon = document.createElement("link");
favicon.rel = "icon";
favicon.href = APP_ICON;
document.head.appendChild(favicon);

const target = document.getElementById("app");
if (!target) throw new Error("#app not found");

mount(App, { target });
