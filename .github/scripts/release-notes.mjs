import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";

const [tag, outputPath] = process.argv.slice(2);
if (!tag || !outputPath) {
  console.error("用法：node release-notes.mjs <版本标签> <输出文件>");
  process.exit(2);
}

const SEMVER = /^v([0-9]+)\.([0-9]+)\.([0-9]+)$/;
const CATEGORY_ORDER = ["新功能", "问题修复", "性能优化", "游戏数据", "其他改进", "回退", "更新内容"];
const TYPE_CATEGORIES = {
  feat: "新功能",
  fix: "问题修复",
  perf: "性能优化",
  data: "游戏数据",
  refactor: "其他改进",
  style: "其他改进",
  docs: "其他改进",
  test: "其他改进",
  build: "其他改进",
  ci: "其他改进",
  chore: "其他改进",
  revert: "回退",
};
const CONVENTIONAL = /^(feat|fix|perf|data|refactor|style|docs|test|build|ci|chore|revert)(?:\(([^()\r\n]+)\))?!?:\s+(.+)$/i;

function git(...args) {
  return execFileSync("git", args, { encoding: "utf8" }).trim();
}

function parseVersion(value) {
  const match = SEMVER.exec(value);
  return match ? match.slice(1, 4).map(Number) : null;
}

function compareVersions(left, right) {
  for (let index = 0; index < 3; index += 1) {
    if (left[index] !== right[index]) return left[index] - right[index];
  }
  return 0;
}

function classify(subject) {
  const match = CONVENTIONAL.exec(subject);
  if (!match) return { category: "更新内容", text: subject };
  const category = TYPE_CATEGORIES[match[1].toLowerCase()];
  const scope = match[2]?.trim();
  const description = match[3].trim();
  return { category, text: scope ? `**${scope}**：${description}` : description };
}

const currentVersion = parseVersion(tag);
if (!currentVersion) {
  console.error(`版本标签格式不正确：${tag}`);
  process.exit(1);
}

const commit = git("rev-parse", `${tag}^{commit}`);
const previousTag = git("tag", "--merged", commit, "--list", "v*")
  .split(/\r?\n/)
  .filter((candidate) => candidate && candidate !== tag)
  .map((candidate) => ({ candidate, version: parseVersion(candidate) }))
  .filter(({ version }) => version && compareVersions(version, currentVersion) < 0)
  .sort((left, right) => compareVersions(right.version, left.version))[0]?.candidate ?? null;

const range = previousTag ? `${previousTag}..${tag}` : tag;
const commits = git("log", range, "--no-merges", "--format=%H%x1f%s")
  .split(/\r?\n/)
  .filter(Boolean)
  .map((record) => {
    const separator = record.indexOf("\x1f");
    return { hash: record.slice(0, separator), subject: record.slice(separator + 1).trim() };
  });

const slug = process.env.GITHUB_REPOSITORY?.trim();
const serverUrl = (process.env.GITHUB_SERVER_URL || "https://github.com").replace(/\/$/, "");
const repoUrl = slug ? `${serverUrl}/${slug}` : "";

const grouped = new Map();
for (const item of commits) {
  const { category, text } = classify(item.subject);
  const shortHash = item.hash.slice(0, 7);
  const reference = repoUrl ? `[${shortHash}](${repoUrl}/commit/${item.hash})` : shortHash;
  const entries = grouped.get(category) ?? [];
  entries.push(`- ${text}（提交 ${reference}）`);
  grouped.set(category, entries);
}

let gameData = "";
try {
  const meta = JSON.parse(readFileSync("data-source/data/meta.json", "utf8"));
  if (typeof meta.version === "string" && meta.version.trim()) {
    const title = typeof meta.versionName?.zh === "string" && meta.versionName.zh.trim()
      ? `「${meta.versionName.zh.trim()}」`
      : "";
    const date = typeof meta.dataUpdated === "string" && meta.dataUpdated.trim()
      ? `（数据日期 ${meta.dataUpdated.trim()}）`
      : "";
    gameData = `> 游戏数据版本：${meta.version.trim()}${title}${date}`;
  }
} catch {
  // 没有元数据时仍可生成提交说明。
}

const notes = [];
if (gameData) notes.push(gameData, "");
if (commits.length === 0) {
  notes.push("## 更新内容", "", "- 本版本没有新的提交记录。", "");
} else {
  for (const category of CATEGORY_ORDER) {
    const entries = grouped.get(category);
    if (!entries?.length) continue;
    notes.push(`## ${category}`, "", ...entries, "");
  }
}

const apkName = (process.env.APK_NAME || "").trim();
const apkSha256 = (process.env.APK_SHA256 || "").trim();
if (apkName) {
  notes.push("## 安装包", "", `- 文件：\`${apkName}\``);
  if (apkSha256) notes.push(`- SHA-256：\`${apkSha256}\``);
  notes.push("");
}
if (repoUrl && previousTag) {
  notes.push(`**完整变更**：[${previousTag}...${tag}](${repoUrl}/compare/${previousTag}...${tag})`);
} else if (repoUrl) {
  notes.push(`**提交记录**：[${tag}](${repoUrl}/commits/${tag})`);
}

const markdown = notes.join("\n").replace(/\n{3,}/g, "\n\n").trimEnd() + "\n";
mkdirSync(dirname(outputPath), { recursive: true });
writeFileSync(outputPath, markdown, "utf8");
console.log(`已生成发行说明：${outputPath}（${commits.length} 条提交${previousTag ? `，对比 ${previousTag}` : "，首个版本"}）`);
