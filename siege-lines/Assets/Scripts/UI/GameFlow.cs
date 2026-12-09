using System;
using SiegeLines.Core;
using SiegeLines.Gameplay;
using UnityEngine;
using UnityEngine.EventSystems;
using UnityEngine.UI;

namespace SiegeLines.UI
{
    public enum FlowState { Splash, Menu, Levels, Shop, Trophies, Playing, Paused, Result }

    /// <summary>
    /// The app's screen flow: splash → menu (live AI battle behind it) → match with HUD →
    /// pause / result → next battle or menu. Owns the UI canvas, its own UI camera (so camera
    /// shake never moves the UI), the event system, dialogs, toasts and the Android back button.
    /// </summary>
    public class GameFlow : MonoBehaviour
    {
        public static GameFlow Instance { get; private set; }

        public FlowState State { get; private set; }
        public MatchController Matches { get; private set; }
        public Camera UiCamera { get; private set; }
        public Canvas Canvas { get; private set; }
        public RectTransform CanvasRect { get; private set; }
        public Toast Toast { get; private set; }

        public SplashScreen Splash { get; private set; }
        public MenuScreen Menu { get; private set; }
        public LevelSelectScreen Levels { get; private set; }
        public ShopScreen Shop { get; private set; }
        public TrophiesScreen Trophies { get; private set; }
        public DailyRewardScreen DailyPanel { get; private set; }
        public HudScreen Hud { get; private set; }
        public PauseScreen Pause { get; private set; }
        public ResultScreen Result { get; private set; }
        public SettingsScreen SettingsPanel { get; private set; }
        public ConfirmDialog Confirm { get; private set; }

        /// <summary>The level being played (kept so Restart can replay it).</summary>
        public LevelData CurrentLevel { get; private set; }
        public bool TutorialActive { get; private set; }

        /// <summary>Stars earned by the last finished campaign level, and whether that was a new best.</summary>
        public int LastStars { get; private set; }
        public bool LastStarsImproved { get; private set; }
        /// <summary>Coins the last battle paid out (before any ad doubling).</summary>
        public int LastCoins { get; private set; }

        /// <summary>Delay between the last capture and the result screen, so the final pop is seen.</summary>
        public float ResultDelay = 1.1f;

        CanvasScaler scaler;
        bool resumeOffered;
        float snapshotTimer;
        public const float SnapshotEvery = 10f;
        float resultTimer = -1f;
        int attractSeed = 101;

        void Awake()
        {
            if (Instance != null && Instance != this) { Destroy(this); return; }
            Instance = this;
        }

        void OnDestroy()
        {
            SaveRunner.Suspending -= SnapshotIfPlaying;
            if (Instance == this) Instance = null;
        }

        void Start()
        {
            Matches = GetComponent<MatchController>();
            Matches.Finished += OnMatchFinished;
            SaveRunner.Suspending += SnapshotIfPlaying;
            BuildCanvas();

            Splash = AddScreen<SplashScreen>("Splash");
            Menu = AddScreen<MenuScreen>("Menu");
            Levels = AddScreen<LevelSelectScreen>("Levels");
            Shop = AddScreen<ShopScreen>("Shop");
            Trophies = AddScreen<TrophiesScreen>("Trophies");
            Hud = AddScreen<HudScreen>("Hud");
            Pause = AddScreen<PauseScreen>("Pause");
            Result = AddScreen<ResultScreen>("Result");
            SettingsPanel = AddScreen<SettingsScreen>("Settings");
            DailyPanel = AddScreen<DailyRewardScreen>("DailyReward");
            Confirm = AddScreen<ConfirmDialog>("Confirm");
            Cosmetics.Apply();
            Achievements.Unlocked += i => ShowToast($"Trophy unlocked: {Achievements.All[i].Title}!");
            Toast = Toast.Create(CanvasRect);

            Matches.StartAttract(attractSeed);
            pendingResume = SavedBattle;
            ShowSplash();
        }

        public void ShowSplash()
        {
            if (Matches.Match == null || !Matches.IsAttract) Matches.StartAttract(++attractSeed);
            Go(FlowState.Splash, Splash, Menu, Levels, Hud, Pause, Result, SettingsPanel, Confirm, Shop, Trophies, DailyPanel);
        }

        T AddScreen<T>(string name) where T : UiScreen
        {
            var rt = Ui.Rect(name, CanvasRect);
            var s = rt.gameObject.AddComponent<T>();
            s.Init(this);
            return s;
        }

        void BuildCanvas()
        {
            var camGo = new GameObject("UiCamera");
            camGo.transform.SetParent(transform, false);
            camGo.transform.position = new Vector3(0f, -500f, 0f); // far from the map
            UiCamera = camGo.AddComponent<Camera>();
            UiCamera.clearFlags = CameraClearFlags.Depth;
            UiCamera.cullingMask = 1 << Theme.Layer;
            UiCamera.orthographic = true;
            UiCamera.depth = 10;
            UiCamera.nearClipPlane = 0.1f;
            UiCamera.farClipPlane = 50f;

            var main = GameRoot.Instance != null ? GameRoot.Instance.MainCamera : Camera.main;
            if (main != null) main.cullingMask &= ~(1 << Theme.Layer);

            var go = new GameObject("Canvas", typeof(RectTransform));
            go.layer = Theme.Layer;
            go.transform.SetParent(transform, false);
            Canvas = go.AddComponent<Canvas>();
            Canvas.renderMode = RenderMode.ScreenSpaceCamera;
            Canvas.worldCamera = UiCamera;
            Canvas.planeDistance = 10f;
            Canvas.pixelPerfect = false;
            scaler = go.AddComponent<CanvasScaler>();
            scaler.uiScaleMode = CanvasScaler.ScaleMode.ScaleWithScreenSize;
            scaler.referenceResolution = new Vector2(1080f, 1920f);
            scaler.screenMatchMode = CanvasScaler.ScreenMatchMode.MatchWidthOrHeight;
            go.AddComponent<GraphicRaycaster>();
            CanvasRect = (RectTransform)go.transform;
            UpdateScaler();

            if (FindAnyObjectByType<EventSystem>() == null)
            {
                var es = new GameObject("EventSystem");
                es.transform.SetParent(transform, false);
                es.AddComponent<EventSystem>();
                es.AddComponent<StandaloneInputModule>();
            }
        }

        /// <summary>Phones (tall) fit the width; tablets and squarer screens fit the height so nothing overflows.</summary>
        void UpdateScaler()
        {
            float w = UiCamera.pixelWidth, h = Mathf.Max(1f, UiCamera.pixelHeight);
            scaler.matchWidthOrHeight = w / h > 0.62f ? 1f : 0f;
        }

        void Update()
        {
            UpdateScaler();
            if (Input.GetKeyDown(KeyCode.Escape)) Back();

            if (State == FlowState.Playing && !TutorialActive)
            {
                snapshotTimer += Time.unscaledDeltaTime;
                if (snapshotTimer >= SnapshotEvery) { snapshotTimer = 0f; SnapshotIfPlaying(); }
            }

            if (resultTimer > 0f)
            {
                resultTimer -= Time.unscaledDeltaTime;
                if (resultTimer <= 0f) ShowResult();
            }
        }

        // ───────────────────────────── flow actions ─────────────────────────────

        void Go(FlowState s, UiScreen show, params UiScreen[] hide)
        {
            State = s;
            foreach (var h in hide) if (h != null) h.Hide();
            if (show != null) show.Show();
            if (Toast != null) Toast.transform.SetAsLastSibling(); // hints always sit above screens
            var audio = Services.AudioService.Instance;
            if (audio != null)
            {
                switch (s)
                {
                    case FlowState.Splash: case FlowState.Menu: case FlowState.Levels:
                        audio.Duck(false); audio.PlayMusic(Services.MusicBank.Track.Menu); break;
                    case FlowState.Playing: audio.Duck(false); audio.PlayMusic(Services.MusicBank.Track.Battle); break;
                    case FlowState.Paused: audio.Duck(true); break;
                }
            }
        }

        public void ShowMenu()
        {
            resultTimer = -1f;
            TutorialActive = false;
            if (Matches.Match == null || !Matches.IsAttract) Matches.StartAttract(++attractSeed);
            Go(FlowState.Menu, Menu, Splash, Levels, Hud, Pause, Result, SettingsPanel, Confirm, Shop, Trophies, DailyPanel);
            Campaign.PrewarmDaily(DateTime.Now); // build today's challenge in the background
            if (pendingResume == null) ClearSnapshot(); // keep an unanswered saved battle until the player decides
            OfferResume();
        }

        // ───────────────────────────── saved battles ─────────────────────────────

        /// <summary>The battle saved when the app last closed mid-play, or null.</summary>
        public MatchSnapshot SavedBattle
        {
            get
            {
                var json = SaveSystem.Data.snapshot;
                if (string.IsNullOrEmpty(json)) return null;
                try
                {
                    var s = JsonUtility.FromJson<MatchSnapshot>(json);
                    return s != null && s.format == MatchSnapshot.Format && s.level != null && s.buildings.Count == s.level.buildings.Count ? s : null;
                }
                catch (Exception) { return null; }
            }
        }

        void SnapshotIfPlaying()
        {
            if ((State != FlowState.Playing && State != FlowState.Paused) || TutorialActive) return;
            var m = Matches.Match;
            if (m == null || m.Ended || m.Level.demo) return;
            var snap = m.Capture();
            snap.stats = Matches.Stats.Save();
            snap.savedAtUnix = DateTimeOffset.UtcNow.ToUnixTimeSeconds();
            SaveSystem.Data.snapshot = JsonUtility.ToJson(snap);
            SaveSystem.MarkDirty();
        }

        /// <summary>Saves the battle now (tests, and the app going to the background).</summary>
        public void SnapshotNow() => SnapshotIfPlaying();

        void ClearSnapshot()
        {
            if (string.IsNullOrEmpty(SaveSystem.Data.snapshot)) return;
            SaveSystem.Data.snapshot = "";
            SaveSystem.MarkDirty();
        }

        /// <summary>Once per launch, the menu asks whether to continue an interrupted battle.</summary>
        void OfferResume()
        {
            if (resumeOffered) return;
            resumeOffered = true;
            var snap = pendingResume;
            if (snap == null) return;
            Ask("Continue your battle?", snap.Describe(), "Resume", () => ResumeBattle(snap),
                () => { pendingResume = null; ClearSnapshot(); ShowToast("Battle discarded"); }, "Discard");
        }

        /// <summary>Read once at launch, before the menu clears the slot.</summary>
        MatchSnapshot pendingResume;

        /// <summary>Lets a test act as a fresh launch: re-read the saved battle and ask again.</summary>
        public void SimulateRelaunch()
        {
            pendingResume = SavedBattle;
            resumeOffered = false;
            ShowMenu();
        }

        public void ResumeBattle(MatchSnapshot snap)
        {
            pendingResume = null;
            resultTimer = -1f;
            CurrentLevel = snap.level;
            TutorialActive = false;
            Matches.ResumeMatch(snap);
            Go(FlowState.Playing, Hud, Menu, Levels, Pause, Result, SettingsPanel, Confirm, Splash, Shop, Trophies, DailyPanel);
            Hud.BindMatch(false);
            SnapshotIfPlaying();      // the slot now holds the resumed battle again
            PauseGame();              // start paused so the player can get their bearings
            ShowToast("Battle restored");
        }

        /// <summary>The menu as reached from the splash: also offers today's login reward if it's waiting.</summary>
        public void ShowMenuFromSplash()
        {
            ShowMenu();
            if (!Confirm.IsShown && DailyReward.CanClaim(DateTime.Now)) DailyPanel.Show();
        }

        public void OpenDailyReward() => DailyPanel.Show();

        public void ShowShop()
        {
            if (Matches.Match == null || !Matches.IsAttract) Matches.StartAttract(++attractSeed);
            Go(FlowState.Shop, Shop, Menu, Levels, Trophies, DailyPanel, Hud, Pause, Result, SettingsPanel, Confirm);
        }

        public void ShowTrophies()
        {
            if (Matches.Match == null || !Matches.IsAttract) Matches.StartAttract(++attractSeed);
            Go(FlowState.Trophies, Trophies, Menu, Levels, Shop, DailyPanel, Hud, Pause, Result, SettingsPanel, Confirm);
        }

        public void ShowLevels()
        {
            if (Matches.Match == null || !Matches.IsAttract) Matches.StartAttract(++attractSeed);
            Go(FlowState.Levels, Levels, Menu, Hud, Pause, Result, SettingsPanel, Confirm, Shop, Trophies, DailyPanel);
        }

        /// <summary>The menu's Play: the training battle first, then the campaign from the first unbeaten level.</summary>
        public void PlayNext()
        {
            if (!Settings.TutorialDone) { PlayTutorial(); return; }
            PlayCampaign(Progress.NextLevel);
        }

        public void PlayCampaign(int n)
        {
            if (!Progress.IsUnlocked(n)) { ShowToast($"Beat level {n - 1} to unlock level {n}"); return; }
            Play(Campaign.Level(n), tutorial: false);
        }

        /// <summary>A fresh generated map at the difficulty chosen in Settings.</summary>
        public void PlayQuickBattle()
        {
            int n = Settings.Battles;
            Settings.Battles = n + 1;
            var level = LevelGenerator.Skirmish(n + 2, Settings.Difficulty);
            level.name = $"Quick battle {n + 1}";
            level.subtitle = $"{Settings.Difficulty} enemy";
            Play(level, tutorial: false);
        }

        public void PlayDaily()
        {
            var today = DateTime.Now;
            Play(Campaign.Daily(today), tutorial: false);
            if (Progress.DailyDone(today)) ShowToast("Already won today. Play again for fun!");
        }

        /// <summary>What the result screen's "next" button does for the level just played.</summary>
        public void Continue()
        {
            var l = CurrentLevel;
            if (l == null || TutorialActive) { PlayNext(); return; }
            if (l.IsCampaign)
            {
                if (l.campaign >= Campaign.Count) { ShowLevels(); return; }
                PlayCampaign(l.campaign + 1);
            }
            else if (l.IsDaily) ShowMenu();
            else PlayQuickBattle();
        }

        public void PlayTutorial()
        {
            var level = LevelData.Demo(Difficulty.Easy);
            level.name = "First Siege";
            Play(level, tutorial: true);
        }

        public void Play(LevelData level, bool tutorial)
        {
            resultTimer = -1f;
            CurrentLevel = level;
            TutorialActive = tutorial;
            pendingResume = null;
            snapshotTimer = 0f;
            ClearSnapshot(); // a new battle replaces any saved one
            Matches.StartMatch(level);
            Go(FlowState.Playing, Hud, Menu, Levels, Pause, Result, SettingsPanel, Confirm, Splash, Shop, Trophies, DailyPanel);
            Hud.BindMatch(tutorial);
        }

        public void Restart()
        {
            if (CurrentLevel == null) { PlayNext(); return; }
            Play(CurrentLevel, TutorialActive);
        }

        public void PauseGame()
        {
            if (State != FlowState.Playing) return;
            Matches.Paused = true;
            Go(FlowState.Paused, Pause);
        }

        public void Resume()
        {
            if (State != FlowState.Paused) return;
            Matches.Paused = false;
            Go(FlowState.Playing, null, Pause, SettingsPanel, Confirm);
        }

        public void LeaveBattle() =>
            Ask("Leave battle?", "This battle won't count.", "Leave", () => ShowMenu());

        public void OpenSettings() => SettingsPanel.Show();

        public void Ask(string title, string body, string yes, Action onYes, Action onNo = null, string no = "Cancel")
        {
            Confirm.Open(title, body, yes, onYes, onNo, no);
        }

        public void ShowToast(string message) => Toast.Show(message);

        void OnMatchFinished(Match m)
        {
            if (State != FlowState.Playing && State != FlowState.Paused) return;
            if (TutorialActive && m.PlayerWon) Settings.TutorialDone = true;
            LastStars = 0; LastStarsImproved = false; LastCoins = 0;
            int lost = Matches.Stats != null ? Matches.Stats.Lost : 0;
            bool firstClear = false;
            if (m.PlayerWon && CurrentLevel != null)
            {
                if (CurrentLevel.IsCampaign || CurrentLevel.IsDaily)
                    LastStars = Campaign.Stars(true, m.Elapsed, CurrentLevel.par, lost);
                if (CurrentLevel.IsCampaign)
                {
                    firstClear = Progress.StarsFor(CurrentLevel.campaign) == 0;
                    LastStarsImproved = Progress.Record(CurrentLevel.campaign, LastStars);
                }
                if (CurrentLevel.IsDaily) Progress.RecordDaily(DateTime.Now);
            }
            if (!TutorialActive && CurrentLevel != null)
            {
                LastCoins = Wallet.RewardFor(m.PlayerWon, LastStars, CurrentLevel.IsCampaign, CurrentLevel.IsDaily, firstClear);
                Wallet.Add(LastCoins);
            }
            Hud.OnMatchOver();
            resultTimer = ResultDelay;
            ClearSnapshot();
            if (Matches.Stats != null)
            {
                var st = Matches.Stats;
                Progress.RecordBattle(m.PlayerWon, m.Elapsed, st.TroopsSent, st.Captured, st.EnemiesDefeated, st.Upgrades,
                                      flawless: st.Lost == 0, daily: CurrentLevel != null && CurrentLevel.IsDaily);
            }
            Achievements.Evaluate();
        }

        void ShowResult()
        {
            var m = Matches.Match;
            if (m == null) return;
            Result.Present(m, Matches.Stats, CurrentLevel, TutorialActive);
            Go(FlowState.Result, Result, Hud, Pause);
        }

        /// <summary>Android back button / Escape: always does the expected "go back" thing.</summary>
        public void Back()
        {
            if (Confirm.IsShown) { Confirm.Cancel(); return; }
            if (DailyPanel.IsShown) { DailyPanel.Hide(); return; }
            if (SettingsPanel.IsShown) { SettingsPanel.Hide(); return; }
            switch (State)
            {
                case FlowState.Splash: Splash.Skip(); break;
                case FlowState.Playing: PauseGame(); break;
                case FlowState.Paused: Resume(); break;
                case FlowState.Result: ShowMenu(); break;
                case FlowState.Levels: case FlowState.Shop: case FlowState.Trophies: ShowMenu(); break;
                case FlowState.Menu:
                    Ask("Quit Siege Lines?", "Your settings are saved.", "Quit", Application.Quit);
                    break;
            }
        }
    }
}
