using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>
    /// Entry point. Created automatically after the first scene loads, so the game needs no
    /// hand-authored scene content. Owns the camera, the sun light and the top-level systems.
    /// </summary>
    public class GameRoot : MonoBehaviour
    {
        public static GameRoot Instance { get; private set; }

        public Camera MainCamera { get; private set; }
        public Light Sun { get; private set; }

        /// <summary>Set by tests to stop the automatic bootstrap.</summary>
        public static bool SuppressAutoBoot;

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.SubsystemRegistration)]
        static void ResetStatics()
        {
            Instance = null;
            GameEvents.ResetAll();
        }

        [RuntimeInitializeOnLoadMethod(RuntimeInitializeLoadType.AfterSceneLoad)]
        static void AutoBoot()
        {
            if (SuppressAutoBoot || Instance != null) return;
            var go = new GameObject("GameRoot");
            DontDestroyOnLoad(go);
            go.AddComponent<GameRoot>();
        }

        void Awake()
        {
            if (Instance != null && Instance != this) { Destroy(gameObject); return; }
            Instance = this;

            Application.targetFrameRate = 60;
            Screen.sleepTimeout = SleepTimeout.NeverSleep;
            Input.multiTouchEnabled = true;

            SetupCamera();
            SetupLighting();
            gameObject.AddComponent<Gameplay.MatchController>();
            gameObject.AddComponent<SaveRunner>();
            gameObject.AddComponent<Services.PerformanceGovernor>();
            gameObject.AddComponent<Services.AudioService>();
            gameObject.AddComponent<UI.GameFlow>();
        }

        void SetupCamera()
        {
            var existing = Camera.main;
            if (existing != null) Destroy(existing.gameObject); // the scene's default camera, if any
            var camGo = new GameObject("MainCamera");
            camGo.tag = "MainCamera";
            camGo.transform.SetParent(transform, false);
            MainCamera = camGo.AddComponent<Camera>();
            MainCamera.clearFlags = CameraClearFlags.SolidColor;
            MainCamera.backgroundColor = new Color(0.36f, 0.72f, 0.88f);
            MainCamera.fieldOfView = 40f;
            MainCamera.nearClipPlane = 0.3f;
            MainCamera.farClipPlane = 120f;
            camGo.AddComponent<AudioListener>();
        }

        void SetupLighting()
        {
            foreach (var l in FindObjectsByType<Light>())
                if (l.type == LightType.Directional) Destroy(l.gameObject);

            var sunGo = new GameObject("Sun");
            sunGo.transform.SetParent(transform, false);
            sunGo.transform.rotation = Quaternion.Euler(52f, -35f, 0f);
            Sun = sunGo.AddComponent<Light>();
            Sun.type = LightType.Directional;
            Sun.color = new Color(1f, 0.97f, 0.9f);
            Sun.intensity = 1.05f;
            Sun.shadows = LightShadows.Soft;
            Sun.shadowStrength = 0.45f;

            RenderSettings.ambientMode = UnityEngine.Rendering.AmbientMode.Flat;
            RenderSettings.ambientLight = new Color(0.62f, 0.66f, 0.72f);
            RenderSettings.fog = false;
            QualitySettings.shadowDistance = 45f;
        }

        /// <summary>Points the camera so the whole map rectangle fits on screen at any aspect ratio.</summary>
        public void FrameMap(float halfWidth, float halfDepth, float topMargin = 0.12f, float bottomMargin = 0.16f)
        {
            var cam = MainCamera;
            var rot = Quaternion.Euler(58f, 0f, 0f);
            cam.transform.rotation = rot;
            Vector3 fwd = rot * Vector3.forward;
            Vector3[] corners =
            {
                new Vector3(-halfWidth, 0, -halfDepth), new Vector3(halfWidth, 0, -halfDepth),
                new Vector3(-halfWidth, 0, halfDepth), new Vector3(halfWidth, 0, halfDepth),
                new Vector3(-halfWidth, 1.6f, halfDepth), new Vector3(halfWidth, 1.6f, halfDepth),
            };
            for (float d = 6f; d < 90f; d += 0.25f)
            {
                cam.transform.position = -fwd * d;
                bool fits = true;
                foreach (var c in corners)
                {
                    Vector3 v = cam.WorldToViewportPoint(c);
                    if (v.z <= 0 || v.x < 0.03f || v.x > 0.97f || v.y < bottomMargin || v.y > 1f - topMargin) { fits = false; break; }
                }
                if (fits) break;
            }
            // centre the rectangle vertically between the margins
            Vector3 lo = cam.WorldToViewportPoint(new Vector3(0, 0, -halfDepth));
            Vector3 hi = cam.WorldToViewportPoint(new Vector3(0, 0, halfDepth));
            float mid = (lo.y + hi.y) * 0.5f, target = (bottomMargin + 1f - topMargin) * 0.5f;
            float worldPerViewport = (2f * halfDepth) / Mathf.Max(0.01f, hi.y - lo.y);
            cam.transform.position += Vector3.forward * (mid - target) * worldPerViewport;
        }
    }
}
