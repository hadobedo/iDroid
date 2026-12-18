// SPDX-License-Identifier: GPL-3.0-or-later
package dev.idroid.panel;

import android.content.Context;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * While iOS is on screen, and only where the user gave iDroid root: a CPU floor for the
 * foreground cgroup (uclamp.min) and a GPU minimum clock (Adreno's KGSL devfreq), both put back
 * as they were once the panel leaves the screen.
 *
 * <p>Why: iOS's frame work (SpringBoard, backboardd, the widget renderer, the host's GPU
 * threads) is bursty, and phones whose power HAL has no performance hint sessions let the
 * governors sit at idle clocks between frames: the GPU at its lowest step, the big cores well
 * under 1 GHz. On a OnePlus 12 (SM8650, Turnip) a 50% floor and 500 MHz took the frames that
 * missed their refresh from about 16% to 7% in the same swipe test. An app may not set either
 * without root.
 *
 * <p>On whenever the privileged bridge in Settings can reach root (Auto or Direct Root on a
 * rooted phone, {@link HostPrivilege#hasRootCapability}). Shizuku over adb runs as the shell
 * user, which may not write either file.
 */
final class PerfBoost {
    private static final String TAG = "iDroid";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "perf-boost");
        t.setDaemon(true);
        return t;
    });
    private static final String SAVED = "/data/local/tmp/idroid-perf-boost.saved";
    private static final String LOOP = "/data/local/tmp/idroid-perf-boost.sh";
    private static final String LOOP_PID = "/data/local/tmp/idroid-perf-boost.pid";
    private static final String PACKAGE = "dev.idroid.panel";
    private static final String UCLAMP_MIN = "50";
    private static final long GPU_MIN_HZ = 500_000_000L;
    private static volatile boolean on;

    private PerfBoost() {}

    /** Whether the bridge can reach root, which the boost needs. */
    static boolean possible(Context ctx) {
        HostPrivilege.getMode(ctx);
        return HostPrivilege.hasRootCapability() && HostPrivilege.hasSuBinary();
    }

    static void enter(Context ctx) {
        if (on || !possible(ctx)) return;
        on = true;
        // The GPU's lowest available step at or above GPU_MIN_HZ; the values before are kept once,
        // so a second enter before an exit does not save the boosted ones. Then a loop puts both
        // back each second while the app runs: the phone's own performance service raises the
        // GPU's minimum for app launches and afterwards writes back the value it saw before,
        // which undid a one-time setting within minutes. What another writes while the loop runs
        // is what is saved: at a cold start the values first saved are the launch boost's, and
        // the service's own write at its end is the phone's usual value. The loop ends, and
        // puts the saved values back, if the app's process goes without an exit.
        run("K=/sys/class/kgsl/kgsl-3d0/devfreq; U=/dev/cpuctl/top-app/cpu.uclamp.min; S=" + SAVED + "; "
                + "L=" + LOOP + "; P=" + LOOP_PID + "; "
                + "[ -f $P ] && kill $(cat $P) 2>/dev/null; "
                + "[ -f $S ] || echo \"$(cat $K/min_freq 2>/dev/null) $(cat $U 2>/dev/null)\" > $S; "
                + "G=$(for f in $(cat $K/available_frequencies 2>/dev/null); do [ $f -ge " + GPU_MIN_HZ
                + " ] && echo $f; done | sort -n | head -1); "
                + "cat > $L <<'EOF'\n"
                + "K=$1; U=$2; S=$3; G=$4; P=$5\n"
                + "echo $$ > $P\n"
                + "read sk sv < $S\n"
                + "while pidof " + PACKAGE + " >/dev/null; do\n"
                + "  k=$(cat $K/min_freq); u=$(cat $U); n=\"$sk $sv\"\n"
                + "  if [ -n \"$G\" ] && [ \"$k\" != \"$G\" ]; then sk=$k; echo $G > $K/min_freq; fi\n"
                + "  case \"$u\" in " + UCLAMP_MIN + ".*) ;; *) sv=$u; echo " + UCLAMP_MIN + " > $U ;; esac\n"
                + "  [ \"$sk $sv\" != \"$n\" ] && [ -f $S ] && echo \"$sk $sv\" > $S\n"
                + "  sleep 1\n"
                + "done\n"
                + "if [ -f $S ]; then read k u < $S; [ -n \"$k\" ] && echo $k > $K/min_freq; "
                + "[ -n \"$u\" ] && echo $u > $U; rm -f $S; fi; rm -f $P\n"
                + "EOF\n"
                + "setsid sh $L $K $U $S \"$G\" $P </dev/null >/dev/null 2>&1 & "
                + "sleep 0.2; "
                + "echo perf-boost on: gpu min $(cat $K/min_freq 2>/dev/null) uclamp.min $(cat $U 2>/dev/null)");
    }

    static void exit() {
        if (!on) return;
        on = false;
        run("K=/sys/class/kgsl/kgsl-3d0/devfreq; U=/dev/cpuctl/top-app/cpu.uclamp.min; S=" + SAVED + "; "
                + "P=" + LOOP_PID + "; [ -f $P ] && kill $(cat $P) 2>/dev/null; rm -f $P; "
                + "if [ -f $S ]; then read k u < $S; [ -n \"$k\" ] && echo $k > $K/min_freq; "
                + "[ -n \"$u\" ] && echo $u > $U; rm -f $S; fi; "
                + "echo perf-boost off: gpu min $(cat $K/min_freq 2>/dev/null) uclamp.min $(cat $U 2>/dev/null)");
    }

    private static void run(String script) {
        worker.execute(() -> {
            try {
                Process p = new ProcessBuilder("su", "-c", script).redirectErrorStream(true).start();
                java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[512];
                for (int n; (n = p.getInputStream().read(buf)) > 0; ) out.write(buf, 0, n);
                int rc = p.waitFor();
                Log.i(TAG, "perf boost (" + rc + "): " + out.toString().trim());
            } catch (Throwable t) {
                Log.i(TAG, "perf boost: no root (" + t.getMessage() + ")");
            }
        });
    }
}
