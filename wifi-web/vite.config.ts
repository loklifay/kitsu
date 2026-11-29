import { defineConfig } from "vite";
import { svelte } from "@sveltejs/vite-plugin-svelte";
import { viteSingleFile } from "vite-plugin-singlefile";

// One self-contained index.html, embedded by the app as a single asset.
export default defineConfig({
    plugins: [svelte(), viteSingleFile()],
    build: {
        target: "es2020",
        outDir: "dist",
        emptyOutDir: true,
        cssCodeSplit: false,
        assetsInlineLimit: 100_000_000,
        chunkSizeWarningLimit: 100_000_000,
        reportCompressedSize: false,
    },
    server: {
        port: 5174,
        proxy: {
            "/api": "http://localhost:8080",
            "/download": "http://localhost:8080",
        },
    },
});
