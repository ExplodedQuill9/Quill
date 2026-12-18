import fs from "node:fs";
import path from "node:path";

const root = process.cwd();
const outDir = path.join(root, "public");

function rm(p) {
  fs.rmSync(p, { recursive: true, force: true });
}
function copy(src, dest) {
  const st = fs.statSync(src);
  if (st.isDirectory()) {
    fs.mkdirSync(dest, { recursive: true });
    for (const name of fs.readdirSync(src)) {
      copy(path.join(src, name), path.join(dest, name));
    }
    return;
  }
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  fs.copyFileSync(src, dest);
}

rm(outDir);
fs.mkdirSync(outDir, { recursive: true });

for (const file of [
  "index.html",
  "app.js",
  "styles.css",
  "sw.js",
  "manifest.webmanifest",
]) {
  copy(path.join(root, file), path.join(outDir, file));
}
copy(path.join(root, "icons"), path.join(outDir, "icons"));

if (!fs.existsSync(path.join(outDir, "index.html"))) {
  console.error("build failed: public/index.html missing");
  process.exit(1);
}
console.log("built public/index.html");
