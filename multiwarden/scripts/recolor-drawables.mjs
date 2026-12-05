#!/usr/bin/env node
/**
 * Multiwarden: writes indigo copies of Bitwarden's blue illustrations and icons.
 *
 * Bitwarden's drawables have their blues written into the XML. Rather than editing them, this
 * writes a recoloured copy of each one into multiwarden/android/res/<same folder>/, which the build
 * uses ahead of Bitwarden's (multiwarden.gradle). Run it again after an upstream sync, so new or
 * changed drawables are picked up:
 *
 *   node multiwarden/scripts/recolor-drawables.mjs
 *
 * Drawables Multiwarden draws itself (the logos) are listed in OWN and left alone.
 */
import { mkdirSync, readdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "../..");
const SOURCES = ["app/src/main/res", "ui/src/main/res"];
const OUT = join(root, "multiwarden/android/res");
const OWN = new Set([
    "logo_bitwarden.xml",
    "logo_bitwarden_icon.xml",
    "logo_shield_icon.xml",
    "ic_shield.xml",
    "ic_launcher_background.xml",
]);
const HEADER =
    "<!-- Multiwarden: recoloured by multiwarden/scripts/recolor-drawables.mjs. -->\n";

// Bitwarden blue -> Multiwarden indigo (same table as the desktop and browser clients).
const RECOLOR = {
    "175ddc": "4c46dd",
    "2a70f4": "5e5feb",
    "418bfb": "7472ee",
    "1a41ac": "3f38c2",
    "0d43af": "3f38c2",
    "1252a3": "3f38c2",
    "0c3276": "34309c",
    "020f66": "1c1a48",
    162455: "1c1a48",
    "6f9df1": "8a86f2",
    "6baefa": "8a86f2",
    "65abff": "8a86f2",
    "79a1e9": "a9a8f7",
    "8ec5ff": "a9a8f7",
    aac3ef: "cacafb",
    bedbff: "cacafb",
    dbe5f6: "e2e2fd",
    dbeafe: "e2e2fd",
    eef6ff: "f0f0fe",
};
// #RRGGBB or #AARRGGBB.
const pattern = new RegExp(
    `#([0-9a-f]{2})?(${Object.keys(RECOLOR).join("|")})(?![0-9a-f])`,
    "gi",
);

function recolor(text) {
    return text.replace(pattern, (match, alpha = "", hex) => {
        const out = RECOLOR[hex.toLowerCase()];
        return `#${alpha}${hex === hex.toUpperCase() ? out.toUpperCase() : out}`;
    });
}

let written = 0;
for (const source of SOURCES) {
    for (const folder of readdirSync(join(root, source))) {
        if (!folder.startsWith("drawable")) {
            continue;
        }
        for (const file of readdirSync(join(root, source, folder))) {
            if (!file.endsWith(".xml") || OWN.has(file)) {
                continue;
            }
            const text = readFileSync(join(root, source, folder, file), "utf8");
            const out = recolor(text);
            if (out === text) {
                continue;
            }
            const target = join(OUT, folder, file);
            mkdirSync(dirname(target), { recursive: true });
            writeFileSync(
                target,
                out.replace(/^(<\?xml[^>]*\?>\n)?/, (decl) => decl + HEADER),
            );
            written++;
        }
    }
}
console.log(`Wrote ${written} recoloured drawables to ${OUT}.`);
