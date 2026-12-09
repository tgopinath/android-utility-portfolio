using System.IO;
using UnityEditor;
using UnityEditor.SceneManagement;
using UnityEngine;

namespace SiegeLines.EditorTools
{
    /// <summary>
    /// Makes a fresh checkout ready with no manual steps: creates the boot scene, registers it in
    /// Build Settings and applies Android player settings. Safe to run repeatedly.
    /// </summary>
    [InitializeOnLoad]
    public static class ProjectSetup
    {
        public const string ScenePath = "Assets/Scenes/Main.unity";
        public const string CompanyName = "Baniantree";
        public const string ProductName = "Siege Lines";
        public const string PackageId = "com.baniantreee.siegelines";

        static ProjectSetup()
        {
            EditorApplication.delayCall += () =>
            {
                if (!Application.isBatchMode) Apply();
            };
        }

        [MenuItem("Siege Lines/Apply Project Setup")]
        public static void Apply()
        {
            EnsureScene();
            ApplyPlayerSettings();
            AssetDatabase.SaveAssets();
        }

        static void EnsureScene()
        {
            if (!File.Exists(ScenePath))
            {
                Directory.CreateDirectory(Path.GetDirectoryName(ScenePath));
                var scene = EditorSceneManager.NewScene(NewSceneSetup.EmptyScene, NewSceneMode.Single);
                EditorSceneManager.SaveScene(scene, ScenePath);
                AssetDatabase.Refresh();
            }
            var scenes = EditorBuildSettings.scenes;
            if (scenes.Length != 1 || scenes[0].path != ScenePath)
                EditorBuildSettings.scenes = new[] { new EditorBuildSettingsScene(ScenePath, true) };
        }

        static void ApplyPlayerSettings()
        {
            PlayerSettings.companyName = CompanyName;
            PlayerSettings.productName = ProductName;
            PlayerSettings.bundleVersion = Core.GameConfig.Version;
            PlayerSettings.SetApplicationIdentifier(UnityEditor.Build.NamedBuildTarget.Android, PackageId);

            PlayerSettings.defaultInterfaceOrientation = UIOrientation.Portrait;
            PlayerSettings.allowedAutorotateToPortrait = true;
            PlayerSettings.allowedAutorotateToPortraitUpsideDown = false;
            PlayerSettings.allowedAutorotateToLandscapeLeft = false;
            PlayerSettings.allowedAutorotateToLandscapeRight = false;

            PlayerSettings.Android.minSdkVersion = AndroidSdkVersions.AndroidApiLevel26;
            PlayerSettings.Android.targetSdkVersion = AndroidSdkVersions.AndroidApiLevelAuto;
            PlayerSettings.SetScriptingBackend(UnityEditor.Build.NamedBuildTarget.Android, ScriptingImplementation.IL2CPP);
            PlayerSettings.Android.renderOutsideSafeArea = false;
            PlayerSettings.SetGraphicsAPIs(BuildTarget.Android, new[] { UnityEngine.Rendering.GraphicsDeviceType.OpenGLES3, UnityEngine.Rendering.GraphicsDeviceType.Vulkan });
            PlayerSettings.colorSpace = ColorSpace.Gamma;

            // release basics
            PlayerSettings.Android.bundleVersionCode = Core.GameConfig.VersionCode;
            PlayerSettings.SplashScreen.show = false;              // the game has its own animated splash
            PlayerSettings.SplashScreen.backgroundColor = new Color(0.07f, 0.10f, 0.19f);
            PlayerSettings.Android.targetArchitectures = AndroidArchitecture.ARM64; // Play requires 64-bit; smaller APK
            ApplyIcon();

            SetLegacyInputHandling();
        }

        /// <summary>Uses the baked emblem icon for every platform (Android picks its sizes from it).</summary>
        static void ApplyIcon()
        {
            if (!File.Exists(IconBaker.IconPath)) IconBaker.Bake();
            var icon = AssetDatabase.LoadAssetAtPath<Texture2D>(IconBaker.IconPath);
            if (icon == null) return;
            PlayerSettings.SetIcons(UnityEditor.Build.NamedBuildTarget.Unknown, new[] { icon }, IconKind.Any);
        }

        /// <summary>The game reads touches through UnityEngine.Input, so force "Input Manager (Old)" or "Both".</summary>
        static void SetLegacyInputHandling()
        {
            var assets = AssetDatabase.LoadAllAssetsAtPath("ProjectSettings/ProjectSettings.asset");
            if (assets == null || assets.Length == 0) return;
            var so = new SerializedObject(assets[0]);
            var prop = so.FindProperty("activeInputHandler");
            if (prop != null && prop.intValue == 1) // 1 = new Input System only
            {
                prop.intValue = 2; // both
                so.ApplyModifiedProperties();
                Debug.Log("[SiegeLines] Active input handling set to 'Both'. Restart the editor for it to take effect.");
            }
        }
    }
}
