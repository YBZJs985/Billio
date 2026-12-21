#!/usr/bin/env python3
"""R2 advisory Kotlin scan. The report is evidence for, and separate from, future UAST Lint."""

import argparse
import json
import re
from collections import Counter
from pathlib import Path

CONTROLS = {
    "AlertDialog": "FoldLedgerConfirmDialog",
    "Button": "FoldLedgerPrimaryButton",
    "Card": "FoldLedgerCard",
    "Checkbox": "FoldLedgerSelectionRow",
    "DropdownMenu": "FoldLedgerActionMenu",
    "DropdownMenuItem": "FoldLedgerMenuItem",
    "FilledTonalButton": "FoldLedgerSecondaryButton",
    "FloatingActionButton": "共用独立记账入口",
    "IconButton": "FoldLedgerIconAction",
    "LinearProgressIndicator": "共用进度组件（待迁移）",
    "ModalBottomSheet": "FoldLedgerBottomSheet",
    "NavigationBar": "RedesignBottomNavBar",
    "NavigationRail": "RedesignNavigationRail",
    "OutlinedButton": "FoldLedgerSecondaryButton",
    "OutlinedTextField": "FoldLedgerInputField",
    "RadioButton": "FoldLedgerSelectionRow",
    "Surface": "FoldLedgerCard",
    "Switch": "FoldLedgerSelectionRow",
    "TextButton": "FoldLedgerTextAction",
    "TextField": "FoldLedgerInputField",
}
R1_NAMES = {
    "TextButton", "OutlinedTextField", "Switch", "DropdownMenu", "DropdownMenuItem",
    "IconButton", "LinearProgressIndicator", "Checkbox", "RadioButton", "AlertDialog",
}
HISTORICAL = {"AdaptiveAppShell.kt", "ShellPanes.kt"}
INSETS_OWNERS = {
    "LedgerRealApp.kt", "CalendarBillOverlay.kt", "RedesignComponents.kt",
    "FoldLedgerOverlaySurface.kt", "RedesignAdaptiveScreens.kt",
}
PRIMITIVE_OWNERS = {"FoldLedgerControls.kt"}
MASK = re.compile(r'//[^\n]*|/\*|"""[\s\S]*?(?:"""|$)|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')
DECLARATION = re.compile(r"\b(?:fun|class|object)\s+(\w+)\s*\(")
CALL = re.compile(r"\b((?:(?:[A-Za-z_]\w*)\.)*[A-Za-z_]\w*)\s*\(")
IMPORT = re.compile(r"^\s*import\s+androidx\.compose\.material3\.([\w*]+)(?:\s+as\s+(\w+))?", re.M)
PRIMARY_DECLARATION = re.compile(
    r"\bfun\s+(?:Modifier\.)?(FoldLedgerPrimaryButton|FoldLedgerDangerButton|foldLedgerActionSurface|"
    r"RedesignQuickAction|ImeDoneButton|RedesignNumericKeypad)\s*\("
)
PRIMARY_RELIEF = re.compile(
    r"\b(?:verticalGradient|horizontalGradient|linearGradient|radialGradient|sweepGradient|"
    r"softFloatingShadow|dropShadow|innerShadow|shadow)\s*\(|\btopHighlightColor\s*="
)
RAW_YELLOW_ACTION = re.compile(
    r"\.background\(\s*(?:RedesignTokens\.AccentYellow|FoldLedgerActionTokens\.Primary\.fill)"
    r"\s*(?:,[^\n]*)?\)\s*\.clickable\b"
    r"|\.background\(\s*if\s*\(\s*(?:\w*Enabled|accent|emphasized|primary)\s*\)\s*"
    r"(?:RedesignTokens\.AccentYellow|FoldLedgerActionTokens\.Primary\.fill)\s+else\s+[^\n)]*\)\s*\.clickable\b"
)
LEGACY_BUTTON_RELIEF = re.compile(r"\bsoftTactileControl\s*\(")


def closing_delimiter(source, start, opening, closing):
    depth = 0
    for index in range(start, len(source)):
        char = source[index]
        if char == opening:
            depth += 1
        elif char == closing:
            depth -= 1
            if depth == 0:
                return index
    return len(source) - 1


def primary_action_hits(source):
    for hit in LEGACY_BUTTON_RELIEF.finditer(source):
        yield hit.start(), "softTactileControl"
    for hit in RAW_YELLOW_ACTION.finditer(source):
        yield hit.start(), "direct yellow clickable"
    for match in PRIMARY_DECLARATION.finditer(source):
        signature_end = closing_delimiter(source, match.end() - 1, "(", ")")
        body_start = source.find("{", signature_end + 1)
        if body_start < 0:
            continue
        body_end = closing_delimiter(source, body_start, "{", "}")
        for hit in PRIMARY_RELIEF.finditer(source, body_start, body_end):
            yield hit.start(), match.group(1)


def strip_literals(source):
    # Preserve offsets and line numbers for diagnostics, including nested Kotlin block comments.
    pieces = []
    offset = 0
    for hit in MASK.finditer(source):
        if hit.start() < offset:
            continue
        pieces.append(source[offset:hit.start()])
        end = hit.end()
        if hit.group() == "/*":
            depth = 1
            for delimiter in re.finditer(r"/\*|\*/", source[end:]):
                depth += 1 if delimiter.group() == "/*" else -1
                if depth == 0:
                    end += delimiter.end()
                    break
            else:
                end = len(source)
        pieces.append(re.sub("[^\n]", " ", source[hit.start():end]))
        offset = end
    pieces.append(source[offset:])
    return "".join(pieces)


def scan(path, source):
    source = strip_literals(source)
    name = Path(path).name
    design_owner = "/designsystem/" in path or "/ui/components/" in path or name == "RedesignTokens.kt"
    imported = {(alias or symbol): symbol for symbol, alias in IMPORT.findall(source)}
    declarations = {match.start(1) for match in DECLARATION.finditer(source)}
    findings = []

    def add(rule, match, symbol, replacement, disposition):
        findings.append({
            "rule": rule, "path": path, "line": source.count("\n", 0, match.start()) + 1,
            "symbol": symbol, "recommendation": replacement, "disposition": disposition,
        })

    for offset, symbol in primary_action_hits(source):
        findings.append({
            "rule": "FoldLedgerPrimaryAction", "path": path,
            "line": source.count("\n", 0, offset) + 1, "symbol": symbol,
            "recommendation": "foldLedgerActionSurface 与纯色动作 Token", "disposition": "review",
        })

    for call in CALL.finditer(source):
        qualified = call.group(1)
        symbol = qualified.rsplit(".", 1)[-1]
        if call.start(1) in declarations:
            continue
        canonical = ""
        if qualified.startswith("androidx.compose.material3."):
            canonical = symbol
        elif "." not in qualified:
            canonical = imported.get(symbol, symbol if "*" in imported else "")
        if canonical in CONTROLS:
            disposition = "controlled-primitive" if name in PRIMITIVE_OWNERS else (
                "owner-review" if design_owner else "review")
            add("FoldLedgerRawControl", call, canonical, CONTROLS[canonical], disposition)
        if not design_owner:
            suffix = source[call.end():]
            if symbol == "Color" and re.match(r"\s*0[xX][\da-fA-F_]+", suffix):
                add("FoldLedgerVisualLiteral", call, symbol, "语义色 Token", "review")
            if symbol in {"RoundedCornerShape", "BorderStroke", "shadow", "softFloatingShadow", "softTactileControl"}:
                if re.search(r"\d+(?:\.\d+)?\.dp\b", suffix.partition("\n")[0]):
                    add("FoldLedgerVisualLiteral", call, symbol, "共用 Shape / 卡面 / 海拔 Token", "review")
            if symbol in {"tween", "spring", "CubicBezierEasing"} and re.search(
                r"(?s)^\s*(?:[\w.]+\s*=\s*)?\d", suffix
            ):
                add("FoldLedgerMotionLiteral", call, symbol, "FoldLedgerMotion 或反馈角色", "review")
        if name not in INSETS_OWNERS and symbol in {
            "imePadding", "navigationBarsPadding", "statusBarsPadding", "windowInsetsPadding", "consumeWindowInsets",
        }:
            add("FoldLedgerInsetsOwner", call, symbol, "窗口壳层或独立面板的 Insets 归属", "review")
    return findings


def scan_main(root):
    scope = root / "app/src/main/java/com/foldledger/app/ui"
    findings = []
    for file in sorted(scope.rglob("*.kt")):
        path = file.relative_to(root).as_posix()
        if file.name in HISTORICAL or re.search(r"/proposal[ABC]/", path):
            continue
        findings.extend(scan(path, file.read_text(encoding="utf-8-sig")))
    for file in sorted((root / "app/src/uiLab").rglob("*.kt")):
        path = file.relative_to(root).as_posix()
        findings.extend(hit for hit in scan(path, file.read_text(encoding="utf-8-sig"))
                        if hit["rule"] == "FoldLedgerPrimaryAction")
    return findings


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--report", type=Path)
    parser.add_argument("--enforce-primary-action", action="store_true")
    args = parser.parse_args()
    findings = scan_main(args.root)
    r1 = [item for item in findings if item["rule"] == "FoldLedgerRawControl"
          and item["symbol"] in R1_NAMES and item["disposition"] != "controlled-primitive"]
    report = {
        "mode": "advisory",
        "r1_raw_control_count": len(r1),
        "r1_controls_by_symbol": dict(Counter(item["symbol"] for item in r1)),
        "rules": dict(Counter(item["rule"] for item in findings)),
        "findings": findings,
    }
    if args.report:
        args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({key: value for key, value in report.items() if key != "findings"}, ensure_ascii=False))
    if args.enforce_primary_action and any(item["rule"] == "FoldLedgerPrimaryAction" for item in findings):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
