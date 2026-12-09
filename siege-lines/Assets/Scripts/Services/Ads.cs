using System;
using UnityEngine;

namespace SiegeLines.Services
{
    /// <summary>
    /// Opt-in rewarded ads only: the player chooses to watch one for a bonus. There are no forced
    /// (interstitial) ads anywhere. The game talks to <see cref="IRewardedAds"/>; a real network
    /// (Unity LevelPlay or AdMob) plugs in as a provider once its app ID is configured. Until then
    /// <see cref="IsReady"/> is false and every "watch an ad" button stays hidden, so a player
    /// never sees a button that does nothing.
    /// </summary>
    public interface IRewardedAds
    {
        string Name { get; }
        bool IsReady { get; }
        /// <summary>Shows an ad; calls back true only if the player watched it to the end.</summary>
        void Show(string placement, Action<bool> done);
    }

    public static class Ads
    {
        public const string DoubleCoins = "double_coins";
        public const string DoubleDaily = "double_daily";

        /// <summary>
        /// v1.0 ships without ads (decided 2026-12-09), so the default provider is never ready, in the editor
        /// too, and no ad button ever shows. To add a network later, set <see cref="Provider"/> at startup to
        /// a wrapper around its SDK. Tests plug in <see cref="SimulatedRewardedAds"/> to exercise the flow.
        /// </summary>
        static IRewardedAds provider;

        public static IRewardedAds Provider
        {
            get => provider ?? (provider = new NoRewardedAds());
            set => provider = value;
        }

        public static bool IsReady => Provider.IsReady;
        public static int Shown { get; private set; }

        public static void Show(string placement, Action<bool> done)
        {
            if (!IsReady) { done?.Invoke(false); return; }
            Shown++;
            var audio = AudioService.Instance;
            if (audio != null) audio.Duck(true);
            Provider.Show(placement, ok =>
            {
                if (audio != null) audio.Duck(false);
                done?.Invoke(ok);
            });
        }
    }

    /// <summary>Shipping default until an ad network is set up: never ready.</summary>
    public class NoRewardedAds : IRewardedAds
    {
        public string Name => "none";
        public bool IsReady => false;
        public void Show(string placement, Action<bool> done) => done?.Invoke(false);
    }

    /// <summary>
    /// Editor-only stand-in that behaves like a real rewarded ad: a full-screen "test ad" card with a
    /// countdown, then the reward. <see cref="NextResult"/> lets tests simulate a skipped ad.
    /// </summary>
    public class SimulatedRewardedAds : IRewardedAds
    {
        public string Name => "simulated";
        public bool IsReady => true;
        public bool NextResult = true;
        public float Seconds = 1.2f;

        public void Show(string placement, Action<bool> done)
        {
            var go = new GameObject("TestAd");
            UnityEngine.Object.DontDestroyOnLoad(go);
            var card = go.AddComponent<TestAdCard>();
            card.Run(placement, Seconds, NextResult, done);
        }
    }

    /// <summary>The simulated ad's screen (an overlay canvas above everything).</summary>
    public class TestAdCard : MonoBehaviour
    {
        float left;
        bool result;
        Action<bool> done;
        UnityEngine.UI.Text count;

        public void Run(string placement, float seconds, bool ok, Action<bool> callback)
        {
            left = seconds; result = ok; done = callback;
            var canvas = gameObject.AddComponent<Canvas>();
            canvas.renderMode = RenderMode.ScreenSpaceOverlay;
            canvas.sortingOrder = 1000;
            var bg = UI.Ui.Image("Backdrop", transform, null, new Color(0f, 0f, 0f, 0.92f), raycast: true);
            bg.rectTransform.anchorMin = Vector2.zero; bg.rectTransform.anchorMax = Vector2.one;
            bg.rectTransform.offsetMin = bg.rectTransform.offsetMax = Vector2.zero;
            var t = UI.Ui.Label("Title", bg.transform, "Test ad\n<size=28>(" + placement + ")</size>", 48);
            t.rectTransform.anchorMin = t.rectTransform.anchorMax = new Vector2(0.5f, 0.6f);
            t.rectTransform.sizeDelta = new Vector2(800f, 200f);
            count = UI.Ui.Label("Count", bg.transform, "", 64, UI.Theme.Gold);
            count.rectTransform.anchorMin = count.rectTransform.anchorMax = new Vector2(0.5f, 0.42f);
            count.rectTransform.sizeDelta = new Vector2(400f, 120f);
        }

        void Update()
        {
            left -= Time.unscaledDeltaTime;
            if (count != null) count.text = Mathf.CeilToInt(Mathf.Max(0f, left)).ToString();
            if (left > 0f) return;
            var cb = done; done = null;
            Destroy(gameObject);
            cb?.Invoke(result);
        }
    }
}
