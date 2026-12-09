using System.Collections.Generic;
using System.Threading.Tasks;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;

namespace SiegeLines.Services
{
    /// <summary>
    /// Plays the synthesised sound effects and music. Effects are rendered at boot (they are tiny);
    /// the two music loops render on a worker thread so startup stays smooth. Reacts to the
    /// current match (only to things that involve the player, so a big battle never becomes noise),
    /// throttles repeats, varies pitch slightly, and follows the Sound / Music settings.
    /// </summary>
    public class AudioService : MonoBehaviour
    {
        public static AudioService Instance { get; private set; }

        public const int Voices = 12;
        public const float MusicVolume = 0.32f;
        public const float DuckedVolume = 0.12f;

        readonly Dictionary<Sfx, AudioClip> clips = new Dictionary<Sfx, AudioClip>();
        readonly Dictionary<Sfx, float> lastPlayed = new Dictionary<Sfx, float>();
        readonly Dictionary<Sfx, int> playCount = new Dictionary<Sfx, int>();
        readonly AudioSource[] voices = new AudioSource[Voices];
        int nextVoice;
        AudioSource musicA, musicB;
        readonly AudioClip[] tracks = new AudioClip[2];
        Task<float[]>[] renders;
        MusicBank.Track? wantTrack;
        bool ducked;
        float musicTarget;
        System.Random rng = new System.Random(5);

        MatchController matches;
        Match boundMatch;
        InputController boundControls;

        /// <summary>How many times each effect actually started (tests read this; works without an audio device).</summary>
        public int Played(Sfx s) => playCount.TryGetValue(s, out int n) ? n : 0;
        public bool MusicReady => tracks[0] != null && tracks[1] != null;
        public MusicBank.Track? CurrentTrack { get; private set; }
        public float MusicLevel => musicA != null ? musicA.volume : 0f;

        void Awake()
        {
            if (Instance != null && Instance != this) { Destroy(this); return; }
            Instance = this;
            for (int i = 0; i < Voices; i++)
            {
                var src = gameObject.AddComponent<AudioSource>();
                src.playOnAwake = false;
                src.spatialBlend = 0f;
                voices[i] = src;
            }
            musicA = gameObject.AddComponent<AudioSource>();
            musicB = gameObject.AddComponent<AudioSource>();
            foreach (var m in new[] { musicA, musicB }) { m.loop = true; m.playOnAwake = false; m.volume = 0f; m.spatialBlend = 0f; }

            foreach (Sfx s in System.Enum.GetValues(typeof(Sfx)))
            {
                var data = SoundBank.Render(s);
                var clip = AudioClip.Create("sfx_" + s, data.Length, 1, Synth.Rate, false);
                clip.SetData(data, 0);
                clips[s] = clip;
            }
            renders = new[]
            {
                Task.Run(() => MusicBank.Render(MusicBank.Track.Menu)),
                Task.Run(() => MusicBank.Render(MusicBank.Track.Battle)),
            };
            GameEvents.SettingsChanged += OnSettingsChanged;
        }

        void Start()
        {
            matches = GetComponent<MatchController>();
            if (matches != null)
            {
                matches.Started += Bind;
                matches.Finished += m => { if (m.PlayerWon) Play(Sfx.Victory); else Play(Sfx.Defeat); StopMusic(); };
                if (matches.Match != null) Bind(matches.Match);
            }
        }

        void OnDestroy()
        {
            GameEvents.SettingsChanged -= OnSettingsChanged;
            if (Instance == this) Instance = null;
        }

        void OnSettingsChanged()
        {
            if (!Settings.Music) { musicA.Stop(); musicB.Stop(); CurrentTrack = null; }
            else if (wantTrack.HasValue && CurrentTrack != wantTrack) PlayMusic(wantTrack.Value);
            if (!Settings.Sound) foreach (var v in voices) v.Stop();
        }

        // ───────────────────────────── effects ─────────────────────────────

        static float MinGap(Sfx s)
        {
            switch (s)
            {
                case Sfx.TowerShot: return 0.07f;
                case Sfx.Arrive: return 0.06f;
                case Sfx.Clash: return 0.05f;
                case Sfx.Click: return 0.03f;
                default: return 0.02f;
            }
        }

        /// <summary>Plays an effect unless sound is off or the same effect played a moment ago.</summary>
        public bool Play(Sfx s, float volume = 1f, float pitchJitter = 0.04f)
        {
            if (!Settings.Sound) return false;
            float now = Time.unscaledTime;
            if (lastPlayed.TryGetValue(s, out float last) && now - last < MinGap(s)) return false;
            lastPlayed[s] = now;
            playCount[s] = Played(s) + 1;

            var src = voices[nextVoice];
            nextVoice = (nextVoice + 1) % Voices;
            src.clip = clips[s];
            src.volume = Mathf.Clamp01(volume);
            src.pitch = 1f + ((float)rng.NextDouble() * 2f - 1f) * pitchJitter;
            src.Play();
            return true;
        }

        public AudioClip ClipFor(Sfx s) => clips[s];

        // ───────────────────────────── music ─────────────────────────────

        public void PlayMusic(MusicBank.Track t)
        {
            wantTrack = t;
            if (!Settings.Music || tracks[(int)t] == null) return;
            if (CurrentTrack == t && musicA.isPlaying) return;
            // swap sources so the old track fades out while the new one fades in
            var tmp = musicA; musicA = musicB; musicB = tmp;
            musicA.clip = tracks[(int)t];
            musicA.volume = 0f;
            musicA.Play();
            CurrentTrack = t;
        }

        public void StopMusic() { wantTrack = null; CurrentTrack = null; }

        /// <summary>Lowers the music (pause menu) without stopping it.</summary>
        public void Duck(bool on) => ducked = on;

        void Update()
        {
            if (renders != null)
            {
                for (int i = 0; i < 2; i++)
                {
                    if (tracks[i] != null || !renders[i].IsCompleted) continue;
                    if (renders[i].IsFaulted) { Debug.LogError("[SiegeLines] Music render failed: " + renders[i].Exception); tracks[i] = AudioClip.Create("none", 1, 1, Synth.Rate, false); continue; }
                    var data = renders[i].Result;
                    var clip = AudioClip.Create(i == 0 ? "music_menu" : "music_battle", data.Length, 1, Synth.Rate, false);
                    clip.SetData(data, 0);
                    tracks[i] = clip;
                    if (wantTrack.HasValue && (int)wantTrack.Value == i) PlayMusic(wantTrack.Value);
                }
                if (tracks[0] != null && tracks[1] != null) renders = null;
            }

            musicTarget = Settings.Music && CurrentTrack.HasValue ? (ducked ? DuckedVolume : MusicVolume) : 0f;
            float step = Time.unscaledDeltaTime / 0.8f;
            musicA.volume = Mathf.MoveTowards(musicA.volume, musicTarget, step * MusicVolume);
            musicB.volume = Mathf.MoveTowards(musicB.volume, 0f, step * MusicVolume);
            if (musicB.volume <= 0f && musicB.isPlaying) musicB.Stop();
            if (musicA.volume <= 0f && !CurrentTrack.HasValue && musicA.isPlaying) musicA.Stop();
        }

        // ───────────────────────────── match hooks ─────────────────────────────

        void Bind(Match m)
        {
            if (boundMatch != null)
            {
                boundMatch.Captured -= OnCaptured;
                boundMatch.SquadArrived -= OnArrived;
                boundMatch.Clashed -= OnClashed;
                boundMatch.TowerFired -= OnTowerFired;
                boundMatch.Upgraded -= OnUpgraded;
            }
            if (boundControls != null) { boundControls.Sent -= OnSent; boundControls.Rejected -= OnRejected; }
            boundMatch = m;
            boundControls = matches.Controls;
            if (m.Level.demo) { boundMatch = null; boundControls = null; return; } // the menu battle is silent
            m.Captured += OnCaptured;
            m.SquadArrived += OnArrived;
            m.Clashed += OnClashed;
            m.TowerFired += OnTowerFired;
            m.Upgraded += OnUpgraded;
            if (boundControls != null) { boundControls.Sent += OnSent; boundControls.Rejected += OnRejected; }
        }

        void OnSent(IReadOnlyList<int> from, int to, int n) { Play(Sfx.Send, 0.8f); Haptics.Tick(); }
        void OnRejected(SendResult r) { Play(Sfx.Denied, 0.7f); Haptics.Tick(); }

        void OnCaptured(Building b, int old)
        {
            if (b.Owner == Owners.Player) { Play(Sfx.Capture); Haptics.Medium(); }
            else if (old == Owners.Player) { Play(Sfx.CaptureLost); Haptics.Heavy(); }
        }

        void OnArrived(Building b, Squad s)
        {
            if (s.Owner == Owners.Player || b.Owner == Owners.Player) Play(Sfx.Arrive, 0.45f, 0.1f);
        }

        void OnClashed(Vector2 at, int a, int b, int k)
        {
            if (a == Owners.Player || b == Owners.Player) Play(Sfx.Clash, Mathf.Lerp(0.4f, 0.9f, k / 5f), 0.12f);
        }

        void OnTowerFired(Building t, Squad s)
        {
            if (t.Owner == Owners.Player || s.Owner == Owners.Player) Play(Sfx.TowerShot, 0.35f, 0.15f);
        }

        void OnUpgraded(Building b)
        {
            if (b.Owner == Owners.Player) { Play(Sfx.Upgrade); Haptics.Medium(); }
        }
    }

    /// <summary>
    /// Short vibrations on Android (VibrationEffect, API 26+). No-ops elsewhere, and when the
    /// Vibration setting is off. Counts pulses so tests can check the wiring on any platform.
    /// </summary>
    public static class Haptics
    {
        public static int Pulses { get; private set; }

#if UNITY_ANDROID && !UNITY_EDITOR
        static AndroidJavaObject vibrator;
        static bool tried;

        static void Vibrate(long ms, int amplitude)
        {
            try
            {
                if (!tried)
                {
                    tried = true;
                    using (var up = new AndroidJavaClass("com.unity3d.player.UnityPlayer"))
                    using (var act = up.GetStatic<AndroidJavaObject>("currentActivity"))
                        vibrator = act.Call<AndroidJavaObject>("getSystemService", "vibrator");
                }
                if (vibrator == null) return;
                using (var ve = new AndroidJavaClass("android.os.VibrationEffect"))
                using (var effect = ve.CallStatic<AndroidJavaObject>("createOneShot", ms, amplitude))
                    vibrator.Call("vibrate", effect);
            }
            catch (System.Exception e) { Debug.LogWarning("[SiegeLines] Vibration unavailable: " + e.Message); vibrator = null; }
        }
#else
        static void Vibrate(long ms, int amplitude) { }
#endif
        // Referencing Handheld.Vibrate makes Unity add the VIBRATE permission to the Android manifest.
        static readonly bool neverTrue = System.DateTime.Now.Year < 2000;

        static void Pulse(long ms, int amplitude)
        {
            if (!Settings.Vibration) return;
            Pulses++;
            if (neverTrue) Handheld.Vibrate();
            Vibrate(ms, amplitude);
        }

        public static void Tick() => Pulse(12, 60);
        public static void Medium() => Pulse(28, 140);
        public static void Heavy() => Pulse(55, 255);
    }
}
