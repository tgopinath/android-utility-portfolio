using System.IO;
using SiegeLines.Gameplay;
using UnityEditor;
using UnityEngine;

namespace SiegeLines.EditorTools
{
    /// <summary>Writes all 100 campaign levels (with their fairness-checked layouts and par times) to one JSON resource.</summary>
    public static class LevelBaker
    {
        public const string Path = "Assets/Resources/Levels/campaign_baked.json";

        [MenuItem("Siege Lines/Bake Campaign Levels")]
        public static void Bake()
        {
            var sw = System.Diagnostics.Stopwatch.StartNew();
            Campaign.ClearCache();
            string json = Campaign.BakeJson();
            File.WriteAllText(Path, json);
            AssetDatabase.ImportAsset(Path);
            Campaign.ClearCache();
            Debug.Log($"[SiegeLines] Baked {Campaign.Count} levels ({json.Length / 1024} KB) in {sw.ElapsedMilliseconds} ms");
        }
    }
}
