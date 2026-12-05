import { test } from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { configFor, normalizeSettings } from "./settings.mjs";
import { sendCommand } from "./simulator.mjs";

test("canvas defaults match the configuration used when no settings are provided", async () => {
    const html = await readFile(new URL("./index.html", import.meta.url), "utf8");
    const settings = normalizeSettings();
    for (const [id, value] of [["display", settings.display], ["dpi", String(settings.dpi)]]) {
        const select = html.match(new RegExp(`<select id="${id}">([\\s\\S]*?)</select>`))?.[1];
        assert.ok(select, `Missing ${id} selector`);
        assert.match(select, new RegExp(`<option value="${value}" selected>`));
    }
    const config = configFor();
    assert.match(config, /resolution = 1280x720\n/);
    assert.match(config, /dpi = 200\n/);
    assert.match(configFor({ display: "480p", dpi: 160 }), /resolution = 800x480[\s\S]*dpi = 160\n/);
});

test("wide preset uses the supported 720p stream and cropped margins", () => {
    const config = configFor({ display: "wide", dpi: 200, input: "rotary", instrumentCluster: true });
    assert.match(config, /resolution = 1280x720\nmarginheight = 220\ncropmargins = true/);
    assert.match(config, /dpi = 200\nnormalizedpi = false\ninputmode = rotary\ninstrumentcluster = true/);
});

test("rejects unknown settings and values, including injected config", () => {
    assert.throws(() => normalizeSettings({ display: "720p\nresolution=other" }), /Invalid simulator setting/);
    assert.throws(() => normalizeSettings({ extra: true }), /Invalid simulator setting/);
    assert.throws(() => normalizeSettings({ dpi: "160" }), /Invalid simulator setting/);
});

test("rejects unknown debug commands and commands without a running simulator", async () => {
    await assert.rejects(sendCommand("quit"), /Unknown simulator command/);
    await assert.rejects(sendCommand("home"), /Start the Desktop Head Unit/);
});
