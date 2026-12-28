package com.faforever.client.util;

import com.faforever.client.update.Version;
import com.sun.jna.Memory;
import com.sun.jna.platform.mac.SystemB;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.ptr.IntByReference;
import lombok.extern.slf4j.Slf4j;

import java.util.Locale;

/**
 * Builds the user agent sent to the lobby server, e.g. {@code downlords-faf-client/2026.12.28 amd64 Windows 11}.
 */
@Slf4j
public final class ClientUserAgent {

  /** The server recognises the official client by this substring, so it must always be present. */
  static final String PRODUCT = "downlords-faf-client";

  /** Size of the {@code login.user_agent} column. MySQL in strict mode fails the whole login if this is exceeded. */
  static final int MAX_LENGTH = 50;

  private ClientUserAgent() {
  }

  public static String create(String version) {
    String osName = System.getProperty("os.name", "unknown");
    return format(version, hostArchitecture(osName, System.getProperty("os.arch", "unknown")), osName);
  }

  /** The OS name comes last because it is the least harmful part to lose if the result has to be truncated. */
  static String format(String version, String architecture, String osName) {
    String userAgent = PRODUCT + "/" + Version.removePrefix(version) + " " + normaliseArchitecture(architecture) + " " + osName;
    return userAgent.length() <= MAX_LENGTH ? userAgent : userAgent.substring(0, MAX_LENGTH).trim();
  }

  static String normaliseArchitecture(String architecture) {
    String lowerCase = architecture.toLowerCase(Locale.ROOT);
    return switch (lowerCase) {
      case "x86_64", "x64" -> "amd64";
      case "aarch64" -> "arm64";
      case "i386", "i686" -> "x86";
      default -> lowerCase;
    };
  }

  /** {@code os.arch} describes the JVM, which on an ARM host may be an emulated x64 one, so ask the OS where possible. */
  private static String hostArchitecture(String osName, String jvmArchitecture) {
    try {
      if (osName.startsWith("Windows")) {
        // Unlike the environment variable of the same name, this is not altered for emulated processes
        return Advapi32Util.registryGetStringValue(WinReg.HKEY_LOCAL_MACHINE,
            "SYSTEM\\CurrentControlSet\\Control\\Session Manager\\Environment", "PROCESSOR_ARCHITECTURE");
      }
      if (osName.startsWith("Mac") && isAppleSilicon()) {
        return "arm64";
      }
    } catch (RuntimeException | LinkageError e) {
      log.warn("Could not determine host architecture, using that of the JVM", e);
    }
    return jvmArchitecture;
  }

  private static boolean isAppleSilicon() {
    Memory value = new Memory(Integer.BYTES);
    value.clear();
    // Set even for processes running under Rosetta; the call fails on Intel Macs, where the key doesn't exist
    int result = SystemB.INSTANCE.sysctlbyname("hw.optional.arm64", value, new IntByReference(Integer.BYTES), null, 0);
    return result == 0 && value.getInt(0) == 1;
  }
}
