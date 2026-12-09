using SiegeLines.Core;
using SiegeLines.UI;
using UnityEngine;

namespace SiegeLines.Services
{
    /// <summary>
    /// Keeps battles smooth on slower phones and saves battery everywhere else.
    ///  • Frame rate: 60 fps in battle, 30 fps on menus (static screens don't need 60).
    ///  • Quality tiers: if a battle can't hold ~45 fps for a few seconds, step down one tier:
    ///    1 = hard shadows, 2 = no shadows and lighter weather, 3 = lower render resolution.
    ///    The tier is remembered for the device in the save file. It never steps back up by itself.
    /// </summary>
    public class PerformanceGovernor : MonoBehaviour
    {
        public const int BattleFps = 60;
        public const int MenuFps = 30;
        public const int MaxTier = 3;
        public const float SlowFrame = 1f / 45f;
        public const float SlowSecondsToStepDown = 3f;
        const float Cooldown = 5f;

        public static PerformanceGovernor Instance { get; private set; }
        public int Tier { get; private set; }
        public float SmoothedFrameTime { get; private set; } = 1f / 60f;

        float slowFor, cooldown;
        int appliedTier = -1;

        void Awake()
        {
            Instance = this;
            Tier = Mathf.Clamp(SaveSystem.Data.qualityTier, 0, MaxTier);
        }

        void Update()
        {
            var flow = GameFlow.Instance;
            bool inBattle = flow != null && flow.State == FlowState.Playing;
            int fps = inBattle ? BattleFps : MenuFps;
            if (Application.targetFrameRate != fps) Application.targetFrameRate = fps;

            if (appliedTier != Tier) Apply();
            if (inBattle) Sample(Time.unscaledDeltaTime);
            else slowFor = 0f;
        }

        /// <summary>Feeds one frame's duration (public so tests can simulate a slow phone).</summary>
        public void Sample(float dt)
        {
            if (dt <= 0f || dt > 0.5f) return;                 // ignore hitches like loading or app switches
            SmoothedFrameTime = Mathf.Lerp(SmoothedFrameTime, dt, 0.1f);
            if (cooldown > 0f) { cooldown -= dt; return; }
            slowFor = SmoothedFrameTime > SlowFrame ? slowFor + dt : 0f;
            if (slowFor >= SlowSecondsToStepDown && Tier < MaxTier)
            {
                Tier++;
                slowFor = 0f;
                cooldown = Cooldown;
                SaveSystem.Data.qualityTier = Tier;
                SaveSystem.MarkDirty();
                Debug.Log($"[SiegeLines] Running slow ({1f / SmoothedFrameTime:0} fps): quality tier {Tier}");
            }
        }

        public void ResetTier() { Tier = 0; SaveSystem.Data.qualityTier = 0; SaveSystem.MarkDirty(); }

        void Apply()
        {
            appliedTier = Tier;
            var sun = GameRoot.Instance != null ? GameRoot.Instance.Sun : null;
            if (sun != null) sun.shadows = Tier == 0 ? LightShadows.Soft : Tier == 1 ? LightShadows.Hard : LightShadows.None;
            QualitySettings.shadowDistance = Tier == 0 ? 45f : 30f;
            WeatherScale = Tier >= 2 ? 0.4f : 1f;
#if !UNITY_EDITOR
            if (Tier >= 3 && Screen.width > 0)
                Screen.SetResolution(Mathf.RoundToInt(Display.main.systemWidth * 0.75f), Mathf.RoundToInt(Display.main.systemHeight * 0.75f), true);
#endif
        }

        /// <summary>Multiplier for weather particle emission (lower tiers draw less).</summary>
        public static float WeatherScale { get; private set; } = 1f;
    }
}
