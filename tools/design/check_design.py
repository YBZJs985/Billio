"""Compare Kotlin source findings with reviewed, statement-specific legacy debt."""
import argparse
from collections import Counter
import json
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "design-review/M5.1R/R2/rules"))
from design_scan import CONTROLS, IMPORT, primary_action_hits, strip_literals

BASELINE = Path(__file__).with_name("legacy.json")
PACKAGE = "app/src/main/java/com/foldledger/app/"
THEME = PACKAGE + "core/designsystem/FoldLedgerAppearance.kt"
SELECTION = PACKAGE + "ui/components/FoldLedgerControls.kt"
TOKEN_FILES = {PACKAGE + "core/designsystem/" + name for name in (
    "FoldLedgerAppearance.kt", "DesignTokens.kt", "FoldLedgerColors.kt", "SubscriptionPalette.kt")}
CONTROLS = set(CONTROLS) | {"DatePicker", "TimePicker", "Slider", "FilterChip", "SegmentedButton",
    "OutlinedIconButton", "FilledIconButton", "CircularProgressIndicator", "InputChip", "ElevatedCard",
    "DatePickerDialog", "TimePickerDialog", "SearchBar", "Snackbar", "NavigationBarItem"}
RULES = {
    "color": r"\bColor\s*(?:\(\s*(?:0[xX][\da-fA-F_]+|[.\d]+\s*,)|\.\s*(?:White|Black|Red|Blue|Green|Yellow|Magenta|Cyan|Gray|LightGray|DarkGray)\b)",
    "shape": r"\b(?:RoundedCornerShape|CutCornerShape|BorderStroke)\s*\(\s*(?:[\w.]+\s*=\s*)?[.\d]+\s*(?:\.dp|[,%)])",
    "shadow": r"\b(?:shadow|dropShadow|innerShadow|softFloatingShadow)\s*\(",
    "motion": r"\b(?:tween|spring|CubicBezierEasing|animate\w*AsState)\s*\(\s*(?:[\w.]+\s*=\s*)?[.\d]+",
    "theme": r"\b(?:MaterialTheme|lightColorScheme|darkColorScheme|dynamicLightColorScheme|dynamicDarkColorScheme)\s*\(",
    "insets": r"\b(?:imePadding|navigationBarsPadding|statusBarsPadding|safeDrawingPadding|windowInsetsPadding|consumeWindowInsets|systemBarsPadding)\s*\(",
}
FUNCTION = re.compile(r"\bfun\s+(?:<[^>]*>\s*)?(?:\w+\.)?(\w+)\s*\(")
CALL = re.compile(r"\b((?:\w+\.)*\w+)\s*\(")


def findings(path, text):
    code = strip_literals(text)
    functions = list(FUNCTION.finditer(code))
    declarations = {m.start(1) for m in functions}
    imports = {alias or name: name for name, alias in IMPORT.findall(code)}
    native = dict((alias or name, name) for name, alias in re.findall(
        r"^\s*import\s+android\.app\.(DatePickerDialog|TimePickerDialog)(?:\s+as\s+(\w+))?", code, re.M))
    hits = []
    for call in CALL.finditer(code):
        name = call[1]
        symbol = name.rsplit(".", 1)[-1]
        picker = native.get(name, symbol if name.startswith("android.app.") else "")
        if picker in {"DatePickerDialog", "TimePickerDialog"}:
            hits.append((call.start(), "platform." + picker))
        canonical = symbol if name.startswith("androidx.compose.material3.") else imports.get(name)
        if canonical is None and "." not in name and "*" in imports:
            canonical = symbol
        if call.start() in declarations or canonical not in CONTROLS:
            continue
        if path == SELECTION and canonical in {"Switch", "Checkbox", "RadioButton"}:
            continue
        hits.append((call.start(), "material." + canonical))
    for rule, pattern in RULES.items():
        if rule == "color" and path in TOKEN_FILES or rule == "theme" and path == THEME:
            continue
        hits.extend((m.start(), rule) for m in re.finditer(pattern, code))
    hits.extend((offset, "primary." + symbol) for offset, symbol in primary_action_hits(code))
    lines = code.splitlines()
    for offset, rule in sorted(hits):
        line = code.count("\n", 0, offset)
        scope = next((f[1] for f in reversed(functions) if f.start() < offset), "<file>")
        statement = " ".join(lines[line].split())
        if (path == PACKAGE + "core/designsystem/FoldLedgerTheme.kt" and rule == "theme"
                and statement == "if (darkTheme) MaterialTheme(colorScheme = M0NeutralDarkColors, content = content)"):
            continue
        if (path == SELECTION and scope == "FoldLedgerUndoBar" and rule == "insets"
                and statement == "Row(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))"):
            continue
        if (path == PACKAGE + "ui/components/FoldLedgerOverlaySurface.kt"
                and scope == "foldLedgerSafeDrawing" and rule == "insets"
                and statement == "return windowInsetsPadding(if (fallback == null) safeDrawing else safeDrawing.union(fallback))"):
            continue
        yield (path, scope, rule, statement), line + 1


def inventory():
    rows = []
    for source in ("main", "uiLab"):
        for file in sorted((ROOT / "app/src" / source).rglob("*.kt")):
            rows.extend(findings(file.relative_to(ROOT).as_posix(), file.read_text(encoding="utf-8-sig")))
    return rows


def check(rows, baseline):
    allowed = baseline.copy()
    failures = []
    for key, line in rows:
        if allowed[key] > 0:
            allowed[key] -= 1
        else:
            failures.append(f"{key[0]}:{line} {key[2]} in {key[1]}: {key[3]}")
    return failures


if __name__ == "__main__":
    argparse.ArgumentParser(description=__doc__).parse_args()
    rows = inventory()
    baseline = Counter({tuple(entry[:4]): entry[4] for entry in json.loads(BASELINE.read_text(encoding="utf8"))})
    failed = check(rows, baseline)
    if failed:
        print("\n".join(failed))
        sys.exit(1)
    print(f"Design check passed. {len(rows)} registered occurrences, 0 new.")
