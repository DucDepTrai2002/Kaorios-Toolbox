package android.security.kaorios.settings;

import android.security.kaorios.hides.HmaPolicy;
import org.lsposed.lsparanoid.Obfuscate;

import java.util.Collections;
import java.util.Set;

@Obfuscate
public final class AdvancedPolicySnapshot {
    public static final AdvancedPolicySnapshot EMPTY =
            new AdvancedPolicySnapshot(false, HmaPolicy.CompiledPolicy.EMPTY, Collections.emptySet(),
                    "0", HmaPolicy.DEFAULT_MANAGER_PACKAGE);

    public static AdvancedPolicySnapshot disabled(String generationToken) {
        return disabled(generationToken, HmaPolicy.DEFAULT_MANAGER_PACKAGE);
    }

    public static AdvancedPolicySnapshot disabled(String generationToken,
                                                  String managerPackage) {
        return new AdvancedPolicySnapshot(false, HmaPolicy.CompiledPolicy.EMPTY, Collections.emptySet(),
                generationToken, managerPackage);
    }

    public final boolean enabled;
    public final HmaPolicy.CompiledPolicy hmaPolicy;
    public final Set<String> legacyHideCallers;
    public final String generationToken;
    public final String managerPackage;
    public final boolean customRomHide;

    public AdvancedPolicySnapshot(boolean enabled, HmaPolicy.CompiledPolicy hmaPolicy,
                                   String generationToken) {
        this(enabled, hmaPolicy, Collections.emptySet(), generationToken,
                HmaPolicy.DEFAULT_MANAGER_PACKAGE, false);
    }

    public AdvancedPolicySnapshot(boolean enabled, HmaPolicy.CompiledPolicy hmaPolicy,
                                  String generationToken, String managerPackage) {
        this(enabled, hmaPolicy, Collections.emptySet(), generationToken, managerPackage, false);
    }

    public AdvancedPolicySnapshot(boolean enabled, HmaPolicy.CompiledPolicy hmaPolicy,
                                  Set<String> legacyHideCallers,
                                  String generationToken, String managerPackage) {
        this(enabled, hmaPolicy, legacyHideCallers, generationToken, managerPackage, false);
    }

    public AdvancedPolicySnapshot(boolean enabled, HmaPolicy.CompiledPolicy hmaPolicy,
                                  Set<String> legacyHideCallers,
                                  String generationToken, String managerPackage,
                                  boolean customRomHide) {
        this.enabled = enabled;
        this.hmaPolicy = hmaPolicy != null ? hmaPolicy : HmaPolicy.CompiledPolicy.EMPTY;
        this.legacyHideCallers = legacyHideCallers != null ? Set.copyOf(legacyHideCallers) : Collections.emptySet();
        this.generationToken = generationToken != null ? generationToken : "0";
        this.managerPackage = managerPackage != null && !managerPackage.isEmpty()
                ? managerPackage : HmaPolicy.DEFAULT_MANAGER_PACKAGE;
        this.customRomHide = customRomHide;
    }

    public long getGeneration() {
        try {
            return Long.parseLong(generationToken);
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
