import unittest
from audit_native_diagnostics import check_native_texts


class NativeDiagnosticsTest(unittest.TestCase):
    def setUp(self):
        header = '[01Jan2026 00:00:00.000] [Server thread/INFO] [net.minecraft.gametest.framework.GameTestServer/]: '
        self.complete = header + '========= 44 GAME TESTS COMPLETE ====\n' + header + 'All 44 required tests passed :)'
        self.debug = '[01Jan2026 00:00:00.000] [main/DEBUG] [forge/]: native setup'
        # Verbatim historical native failure, Water gate20261020T224535Z latest.log:58.
        self.real_warn = ('[21Oct2026 09:46:03.457] [main/WARN] [net.minecraftforge.common.loot.LootModifierManager/]: '
                          'Could not decode GlobalLootModifier with json id thirst:add_loot_shipwreck_supply '
                          '- error: Unknown registry key in ResourceKey[minecraft:root / forge:global_loot_modifier_serializers]: thirst:add_loot_table')

    def test_actual_warn_is_failed_operation_in_latest(self):
        with self.assertRaisesRegex(AssertionError, 'failed operations'):
            check_native_texts(self.complete + '\n' + self.real_warn, '', 44)

    def test_actual_warn_is_failed_operation_in_debug(self):
        with self.assertRaisesRegex(AssertionError, 'failed operations'):
            check_native_texts(self.complete, self.real_warn, 44)

    def test_error_fatal_and_mixin_failure_in_either_log(self):
        for cause in ['/ERROR]', '/FATAL]', '[ERROR]', '[FATAL]', 'Mixin apply failed']:
            for in_latest in [True, False]:
                with self.subTest(cause=cause, in_latest=in_latest), self.assertRaisesRegex(AssertionError, 'failed operations'):
                    check_native_texts(self.complete + ('\n' + cause if in_latest else ''),
                                       self.debug + ('' if in_latest else '\n' + cause), 44)

    def test_completion_count_is_not_a_verdict(self):
        for text in ['', 'All 44 required tests passed', '44 GAME TESTS COMPLETE', self.complete]:
            with self.subTest(text=text), self.assertRaises(AssertionError):
                check_native_texts(text, self.debug, 43)
        with self.assertRaisesRegex(AssertionError, 'exact required native completion'):
            check_native_texts(self.complete.replace('44 GAME', '144 GAME'), self.debug, 44)

    def test_reviewed_probe_is_not_blanket_severity_rejection(self):
        check_native_texts(self.complete, self.debug + '\n[main/DEBUG] Failed to load resource META-INF/jarjar/metadata.json', 44)
        check_native_texts(self.complete + '\n[main/WARN] Fresh configuration defaults initialized', self.debug, 44)

    def test_missing_actual_debug_evidence_rejected(self):
        for debug in ['', self.debug.replace('/DEBUG]', '/INFO]'), 'quoted: ' + self.debug]:
            with self.subTest(debug=debug), self.assertRaisesRegex(AssertionError, 'DEBUG-level evidence'):
                check_native_texts(self.complete, debug, 44)


if __name__ == '__main__':
    unittest.main()
