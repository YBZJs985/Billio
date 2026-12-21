package com.foldledger.lint;

import com.android.tools.lint.client.api.UElementHandler;
import com.android.tools.lint.detector.api.*;
import com.intellij.psi.PsiClass;
import com.intellij.psi.PsiMethod;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Pattern;
import org.jetbrains.uast.*;

/** Resolve the actual Compose/platform declaration before applying an ownership rule. */
public final class DesignDetector extends Detector implements SourceCodeScanner {
    static final Issue ISSUE = Issue.create("FoldLedgerDesignOwner", "FoldLedger design role bypass",
        "Use the shared component, appearance token or designated Insets owner. Legacy entries " +
        "identify an exact file, function, resolved symbol, source anchor and occurrence.",
        Category.CORRECTNESS, 7, Severity.ERROR,
        new Implementation(DesignDetector.class, Scope.JAVA_FILE_SCOPE));

    private static final Set<String> CONTROLS = Set.of(
        "AlertDialog", "Button", "Card", "Checkbox", "DropdownMenu", "DropdownMenuItem",
        "FilledTonalButton", "FloatingActionButton", "IconButton", "LinearProgressIndicator",
        "ModalBottomSheet", "NavigationBar", "NavigationRail", "OutlinedButton", "OutlinedTextField",
        "RadioButton", "Surface", "Switch", "TextButton", "TextField", "DatePicker", "DatePickerDialog",
        "TimePicker", "Slider", "FilterChip", "SegmentedButton", "OutlinedIconButton", "FilledIconButton",
        "CircularProgressIndicator", "InputChip", "ElevatedCard", "SearchBar", "Snackbar", "NavigationBarItem");
    private static final Set<String> INSETS = Set.of("imePadding", "navigationBarsPadding", "statusBarsPadding",
        "safeDrawingPadding", "windowInsetsPadding", "consumeWindowInsets", "systemBarsPadding");
    private static final Set<String> MOTION = Set.of("tween", "spring", "CubicBezierEasing");
    private static final String PKG = "src/main/java/com/foldledger/app/";
    private static final String CONTROLS_FILE = PKG + "ui/components/FoldLedgerControls.kt";
    private static final Set<String> COLOR_OWNERS = Set.of(PKG + "core/designsystem/FoldLedgerColors.kt",
        PKG + "core/designsystem/FoldLedgerAppearance.kt", PKG + "core/designsystem/DesignTokens.kt",
        PKG + "core/designsystem/SubscriptionPalette.kt");
    private static final Pattern LITERAL = Pattern.compile("(?<![\\w.])(?:0[xX][\\da-fA-F_]+|\\d+(?:\\.\\d+)?[fFL]?)(?!\\w)");
    private static final Set<String> REGISTERED = readDebt();

    private static Set<String> readDebt() {
        try (InputStream input = DesignDetector.class.getResourceAsStream("/legacy-symbols.txt")) {
            if (input == null) throw new IllegalStateException("Missing design ownership register");
            return new HashSet<>(new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8)).lines().toList());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    @Override public List<Class<? extends UElement>> getApplicableUastTypes() {
        return List.of(UCallExpression.class);
    }

    @Override public UElementHandler createUastHandler(JavaContext context) {
        String path = context.getProject().getDir().toPath().relativize(context.file.toPath()).toString().replace('\\', '/');
        if (!(path.startsWith("src/main/") || path.startsWith("src/uiLab/"))) return null;
        Map<String, Integer> counts = new HashMap<>();
        return new UElementHandler() {
            @Override public void visitCallExpression(UCallExpression call) {
                PsiMethod target = call.resolve();
                if (target == null) return;
                PsiClass type = target.getContainingClass();
                if (type == null || type.getQualifiedName() == null) return;
                String owner = type.getQualifiedName();
                String name = target.isConstructor() ? type.getName() : target.getName().split("-", 2)[0];
                if (name == null || !restricted(owner, name, path, call)) return;
                Location location = context.getNameLocation(call);
                String anchor = call.getSourcePsi() == null ? call.asSourceString() : call.getSourcePsi().getText();
                String firstLine = anchor.lines().findFirst().orElse("").strip();
                String identity = path + "|" + method(call) + "|" + owner + "." + name + "|" + digest(firstLine);
                String key = identity + "|" + counts.merge(identity, 1, Integer::sum);
                if (!REGISTERED.contains(key)) context.report(ISSUE, call, location, "Unregistered design call [" + key + "]");
            }
        };
    }

    private static boolean restricted(String owner, String name, String path, UCallExpression call) {
        if (owner.startsWith("androidx.compose.material3.")) {
            if (CONTROLS.contains(name)) return !(path.equals(CONTROLS_FILE) && Set.of("Switch", "Checkbox", "RadioButton").contains(name));
            if (Set.of("MaterialTheme", "lightColorScheme", "darkColorScheme", "dynamicLightColorScheme",
                "dynamicDarkColorScheme").contains(name)) return !path.equals(PKG + "core/designsystem/FoldLedgerAppearance.kt");
        }
        if (owner.equals("android.app.DatePickerDialog") || owner.equals("android.app.TimePickerDialog"))
            return (name.equals("DatePickerDialog") || name.equals("TimePickerDialog")) ;
        if (owner.startsWith("androidx.compose.foundation.layout.") && INSETS.contains(name))
            return !(path.equals(CONTROLS_FILE) && method(call).equals("FoldLedgerUndoBar"))
                && !(path.equals(PKG + "ui/components/FoldLedgerOverlaySurface.kt")
                    && method(call).equals("foldLedgerSafeDrawing") && name.equals("windowInsetsPadding"));
        if (!owner.startsWith("androidx.compose.")) return false;
        if (Set.of("shadow", "dropShadow", "innerShadow").contains(name)) return true;
        boolean color = name.equals("Color") && owner.startsWith("androidx.compose.ui.graphics.");
        boolean visual = Set.of("RoundedCornerShape", "CutCornerShape", "BorderStroke").contains(name);
        if (!(color || visual || MOTION.contains(name)) || color && COLOR_OWNERS.contains(path)) return false;
        return call.getValueArguments().stream().anyMatch(a -> LITERAL.matcher(a.asSourceString()).find());
    }

    private static String method(UElement element) {
        for (UElement parent = element.getUastParent(); parent != null; parent = parent.getUastParent())
            if (parent instanceof UMethod method) return method.getName();
        return "<initializer>";
    }

    private static String digest(String line) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(line.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes, 0, 12);
        } catch (NoSuchAlgorithmException ex) {
            throw new AssertionError(ex);
        }
    }
}
