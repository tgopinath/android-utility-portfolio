using System;
using System.IO;
using System.Linq;
using UnityEditor;
using UnityEditor.Build.Reporting;
using UnityEngine;

namespace SiegeLines.EditorTools
{
    /// <summary>
    /// Command-line builds. Example:
    /// Unity -batchmode -quit -projectPath . -executeMethod SiegeLines.EditorTools.BuildScript.BuildAndroidApk -logFile Logs/build.log
    /// Optional args: -buildOutput &lt;path&gt;  -development  -aab
    /// </summary>
    public static class BuildScript
    {
        [MenuItem("Siege Lines/Build Android APK")]
        public static void BuildAndroidApkMenu() => Build(false, EditorUserBuildSettings.development);

        public static void BuildAndroidApk() => Build(false, HasArg("-development"));
        public static void BuildAndroidBundle() => Build(true, false);

        /// <summary>Used by CI/tests: only applies setup and compiles scripts (exit code 0 = OK).</summary>
        public static void SetupOnly()
        {
            ProjectSetup.Apply();
            Debug.Log("[SiegeLines] Setup complete.");
        }

        static void Build(bool appBundle, bool development)
        {
            ProjectSetup.Apply();
            LevelBaker.Bake(); // ship pre-built levels: no fairness simulations on the phone

            EditorUserBuildSettings.buildAppBundle = appBundle || HasArg("-aab");
            string ext = EditorUserBuildSettings.buildAppBundle ? "aab" : "apk";
            string output = GetArg("-buildOutput") ?? $"Builds/Android/SiegeLines-{Core.GameConfig.Version}.{ext}";
            Directory.CreateDirectory(Path.GetDirectoryName(Path.GetFullPath(output)));

            ConfigureSigning();

            var options = new BuildPlayerOptions
            {
                scenes = EditorBuildSettings.scenes.Where(s => s.enabled).Select(s => s.path).ToArray(),
                locationPathName = output,
                target = BuildTarget.Android,
                targetGroup = BuildTargetGroup.Android,
                options = development ? BuildOptions.Development : BuildOptions.None
            };

            BuildReport report = BuildPipeline.BuildPlayer(options);
            var s = report.summary;
            Debug.Log($"[SiegeLines] Build {s.result}: {s.outputPath} ({s.totalSize / (1024f * 1024f):0.0} MB, {s.totalErrors} errors, {s.totalTime})");
            if (Application.isBatchMode) EditorApplication.Exit(s.result == BuildResult.Succeeded ? 0 : 1);
        }

        /// <summary>
        /// Release signing from environment variables (never committed):
        /// SIEGE_KEYSTORE, SIEGE_KEYSTORE_PASS, SIEGE_KEY_ALIAS, SIEGE_KEY_PASS. Without them the
        /// debug key is used, which is fine for sideloading but not for Google Play.
        /// </summary>
        static void ConfigureSigning()
        {
            string ks = Environment.GetEnvironmentVariable("SIEGE_KEYSTORE");
            if (string.IsNullOrEmpty(ks) || !File.Exists(ks))
            {
                PlayerSettings.Android.useCustomKeystore = false;
                return;
            }
            PlayerSettings.Android.useCustomKeystore = true;
            PlayerSettings.Android.keystoreName = ks;
            PlayerSettings.Android.keystorePass = Environment.GetEnvironmentVariable("SIEGE_KEYSTORE_PASS");
            PlayerSettings.Android.keyaliasName = Environment.GetEnvironmentVariable("SIEGE_KEY_ALIAS");
            PlayerSettings.Android.keyaliasPass = Environment.GetEnvironmentVariable("SIEGE_KEY_PASS");
        }

        static bool HasArg(string name) => Environment.GetCommandLineArgs().Contains(name);

        static string GetArg(string name)
        {
            var args = Environment.GetCommandLineArgs();
            for (int i = 0; i < args.Length - 1; i++)
                if (args[i] == name) return args[i + 1];
            return null;
        }
    }
}
