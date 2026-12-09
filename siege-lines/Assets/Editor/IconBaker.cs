using System.IO;
using SiegeLines.UI;
using UnityEditor;
using UnityEngine;

namespace SiegeLines.EditorTools
{
    /// <summary>
    /// Renders the app icon from the game's own emblem shape: a gold shield-and-tower on a deep blue
    /// gradient with a soft glow. 1024×1024, anti-aliased, no imported art.
    /// </summary>
    public static class IconBaker
    {
        public const string IconPath = "Assets/Art/AppIcon.png";
        public const int Size = 1024;

        [MenuItem("Siege Lines/Bake App Icon")]
        public static void Bake()
        {
            Directory.CreateDirectory(Path.GetDirectoryName(IconPath));
            File.WriteAllBytes(IconPath, Render(Size).EncodeToPNG());
            AssetDatabase.ImportAsset(IconPath);
            var imp = (TextureImporter)AssetImporter.GetAtPath(IconPath);
            imp.textureType = TextureImporterType.Default;
            imp.mipmapEnabled = false;
            imp.alphaIsTransparency = false;
            imp.textureCompression = TextureImporterCompression.Uncompressed;
            imp.SaveAndReimport();
            Debug.Log("[SiegeLines] App icon baked: " + IconPath);
        }

        public static Texture2D Render(int size)
        {
            var tex = new Texture2D(size, size, TextureFormat.RGBA32, false);
            var px = new Color[size * size];
            var top = new Color(0.17f, 0.40f, 0.86f);
            var bottom = new Color(0.07f, 0.13f, 0.32f);
            var gold = new Color(1f, 0.78f, 0.22f);
            var goldDark = new Color(0.86f, 0.55f, 0.10f);
            float emblemScale = 256f / (size * 0.66f);           // emblem fills ~66% of the icon
            Vector2 centre = new Vector2(size * 0.5f, size * 0.5f);
            for (int y = 0; y < size; y++)
                for (int x = 0; x < size; x++)
                {
                    float v = y / (float)(size - 1);
                    var bg = Color.Lerp(bottom, top, v);
                    float glow = Mathf.Clamp01(1f - (new Vector2(x, y) - centre).magnitude / (size * 0.55f));
                    bg = Color.Lerp(bg, new Color(0.45f, 0.70f, 1f), glow * glow * 0.45f);

                    // emblem, with a soft drop shadow below it
                    Vector2 ep = (new Vector2(x, y) - centre) * emblemScale + new Vector2(128f, 128f);
                    Vector2 sp = (new Vector2(x, y + size * 0.018f) - centre) * emblemScale + new Vector2(128f, 128f);
                    float shadow = Mathf.Clamp01(0.5f - UiSprites.EmblemSdf(sp) / 6f) * 0.35f;
                    bg = Color.Lerp(bg, new Color(0.02f, 0.04f, 0.12f), shadow);
                    float a = Mathf.Clamp01(0.5f - UiSprites.EmblemSdf(ep) / emblemScale);
                    var g = Color.Lerp(goldDark, gold, Mathf.Clamp01(v * 1.4f - 0.1f));
                    var c = Color.Lerp(bg, g, a);
                    c.a = 1f;
                    px[y * size + x] = c;
                }
            tex.SetPixels(px);
            tex.Apply();
            return tex;
        }
    }
}
