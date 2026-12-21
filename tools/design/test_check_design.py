import unittest
from collections import Counter

from check_design import check, findings


class DesignGateTest(unittest.TestCase):
    path = "app/src/main/java/com/foldledger/app/ui/subscriptions/RegressionProbe.kt"

    def inspect(self, source):
        return list(findings(self.path, source))

    def test_alias_and_material_and_visual_roles(self):
        rows = self.inspect("""import androidx.compose.material3.Switch as RawSwitch
            fun Demo() {
                RawSwitch(false, {})
                androidx.compose.material3.OutlinedTextField("", {})
                Color(0xFF7755BB)
                RoundedCornerShape(17.dp)
                Modifier.shadow(4.dp)
                tween(300)
                Modifier.imePadding()
                MaterialTheme()
            }""")
        self.assertEqual({key[2] for key, _ in rows}, {
            "material.Switch", "material.OutlinedTextField", "color", "shape",
            "shadow", "motion", "insets", "theme"})
        self.assertEqual(len(check(rows, Counter())), 8)

    def test_registered_statement_cannot_cover_another_copy(self):
        one = self.inspect("fun Demo() {\nColor(0xFFFFFFFF)\n}")
        two = self.inspect("fun Demo() {\nColor(0xFFFFFFFF)\nColor(0xFFFFFFFF)\n}")
        self.assertEqual(len(check(two, Counter(k for k, _ in one))), 1)

    def test_wrapped_calls_comments_and_text(self):
        self.assertEqual(self.inspect('''import androidx.compose.material3.*
            fun Demo() {
                FoldLedgerPrimaryButton("Switch(false)", {})
                // Switch(false)
                /* Color(0xFFFF0000) */
            }'''), [])


if __name__ == "__main__":
    unittest.main()
