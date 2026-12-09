using System.Collections;
using System.Collections.Generic;
using NUnit.Framework;
using SiegeLines.Core;
using SiegeLines.Services;
using SiegeLines.UI;
using Unity.Profiling;
using UnityEngine;
using UnityEngine.TestTools;

namespace SiegeLines.Tests
{
    public class PerformancePlayTests
    {
        GameFlow flow;

        [UnitySetUp]
        public IEnumerator Boot()
        {
            for (int i = 0; i < 120 && GameFlow.Instance == null; i++) yield return null;
            flow = GameFlow.Instance;
            Time.timeScale = 1f;
            Settings.ResetAll();
            Settings.TutorialDone = true;
            PerformanceGovernor.Instance.ResetTier();
            flow.ShowMenu();
            yield return null;
        }

        [TearDown] public void After() { Time.timeScale = 1f; PerformanceGovernor.Instance.ResetTier(); }

        static IEnumerator Wait(float seconds)
        {
            float until = Time.realtimeSinceStartup + seconds;
            while (Time.realtimeSinceStartup < until) yield return null;
        }

        [UnityTest]
        public IEnumerator FrameRate_Is60InBattle_And30OnMenus()
        {
            yield return null;
            Assert.AreEqual(PerformanceGovernor.MenuFps, Application.targetFrameRate);
            Progress.UnlockThrough(10);
            flow.PlayCampaign(10);
            yield return null;
            Assert.AreEqual(PerformanceGovernor.BattleFps, Application.targetFrameRate);
            flow.PauseGame();
            yield return null;
            Assert.AreEqual(PerformanceGovernor.MenuFps, Application.targetFrameRate, "paused = static screen");
        }

        [UnityTest]
        public IEnumerator SlowPhone_StepsQualityDown_AndRemembersIt()
        {
            flow.PlayCampaign(1);
            yield return null;
            var gov = PerformanceGovernor.Instance;
            for (int i = 0; i < 400; i++) gov.Sample(1f / 30f); // 13 s at 30 fps
            yield return null;
            Assert.GreaterOrEqual(gov.Tier, 1);
            for (int i = 0; i < 2000 && gov.Tier < 2; i++) gov.Sample(1f / 25f);
            yield return null;
            Assert.AreEqual(LightShadows.None, GameRoot.Instance.Sun.shadows, "tier 2 turns shadows off");
            Assert.AreEqual(gov.Tier, SaveSystem.Data.qualityTier, "remembered for this device");
            int tier = gov.Tier;
            for (int i = 0; i < 2000; i++) gov.Sample(1f / 60f);
            Assert.AreEqual(tier, gov.Tier, "a fast patch doesn't flip it back and forth");
        }

        /// <summary>Median bytes allocated per frame (the median ignores the editor's occasional big spikes).</summary>
        static IEnumerator GcPerFrame(int frames, List<long> into)
        {
            using (var gc = ProfilerRecorder.StartNew(ProfilerCategory.Memory, "GC Allocated In Frame"))
            {
                for (int i = 0; i < 5; i++) yield return null;
                for (int i = 0; i < frames; i++) { yield return null; if (gc.Valid) into.Add(gc.LastValue); }
            }
        }

        static long Median(List<long> x) { if (x.Count == 0) return -1; x.Sort(); return x[x.Count / 2]; }

        [UnityTest]
        public IEnumerator HeavyBattle_RendersSmoothly_WithLittleGarbage()
        {
            Progress.UnlockThrough(100);
            flow.PlayCampaign(100);
            var m = flow.Matches.Match;
            yield return Wait(1f);
            var frames = new List<float>();
            float until = Time.realtimeSinceStartup + 4f;
            while (Time.realtimeSinceStartup < until && !m.Ended) { yield return null; frames.Add(Time.unscaledDeltaTime); }
            frames.Sort();
            float median = frames[frames.Count / 2];

            // The editor and test runner allocate tens of KB per frame on their own, so compare the battle
            // with the whole game switched off at the same frame rate; the difference is the game's garbage.
            // alternate game-on and game-off windows so slow drift in the editor's own allocations cancels out
            var on = new List<long>(); var off = new List<long>();
            for (int round = 0; round < 3; round++)
            {
                yield return GcPerFrame(45, on);
                GameRoot.Instance.gameObject.SetActive(false);  // the governor stops too, so fps stays at 60
                yield return GcPerFrame(45, off);
                GameRoot.Instance.gameObject.SetActive(true);
            }
            yield return null;
            long battle = Median(on), baseline = Median(off);
            TestContext.WriteLine($"median frame {median * 1000f:0.0} ms; GC in battle {battle} B/frame vs editor baseline {baseline} B/frame");
            Assert.Less(median, 1f / 50f, "the editor holds 50+ fps on the heaviest level");
            if (battle >= 0) Assert.Less(battle - baseline, 2048, "the game itself adds under 2 KB of garbage per frame");
        }
    }
}
