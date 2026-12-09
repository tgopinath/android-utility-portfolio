using NUnit.Framework;
using SiegeLines.Core;
using UnityEngine;

namespace SiegeLines.Tests
{
    public class CoreTests
    {
        [Test]
        public void Pool_ReusesReleasedItems()
        {
            var pool = new Pool<object>(() => new object());
            var a = pool.Get();
            pool.Release(a);
            Assert.AreSame(a, pool.Get());
            Assert.AreEqual(1, pool.CountCreated);
        }

        [Test]
        public void MeshBuilder_BoxHasFlatFacesFacingOutward()
        {
            var b = new MeshBuilder();
            b.AddBox(Vector3.zero, Vector3.one, Color.white);
            var m = b.ToMesh("t");
            Assert.AreEqual(10, b.TriangleCount); // 5 faces, no bottom
            var v = m.vertices; var n = m.normals; var t = m.triangles;
            for (int i = 0; i < t.Length; i += 3)
            {
                Vector3 c = (v[t[i]] + v[t[i + 1]] + v[t[i + 2]]) / 3f;
                Assert.Greater(Vector3.Dot(c, n[t[i]]), 0f, "face normal must point away from the centre");
            }
        }

        [Test]
        public void ArtFactory_BuildsEveryBuildingTypeAndLevel()
        {
            foreach (BuildingType type in System.Enum.GetValues(typeof(BuildingType)))
                for (int lvl = 1; lvl <= GameConfig.MaxBuildingLevel; lvl++)
                {
                    var m = ArtFactory.Building(type, lvl);
                    Assert.IsNotNull(m);
                    Assert.Greater(m.triangles.Length, 30, $"{type} L{lvl} too simple");
                    Assert.Less(m.vertexCount, 4000, $"{type} L{lvl} too heavy for mobile");
                }
        }

        [Test]
        public void ArtFactory_SoldierIsLowPoly()
        {
            Assert.Less(ArtFactory.Soldier().vertexCount, 400);
        }

        [Test]
        public void Shaders_AreFoundFromResources()
        {
            Assert.IsNotNull(Shader.Find("SiegeLines/LowPoly"));
            Assert.IsNotNull(Shader.Find("SiegeLines/Line"));
            Assert.IsNotNull(Shader.Find("SiegeLines/UnlitFx"));
        }

        [Test]
        public void Owners_HaveDistinctColours()
        {
            for (int a = 0; a < Owners.Max; a++)
                for (int b = a + 1; b < Owners.Max; b++)
                    Assert.Greater(Vector4.Distance(Owners.ColorOf(a), Owners.ColorOf(b)), 0.2f);
        }

        [Test]
        public void BuildingStats_AreSane()
        {
            foreach (BuildingType type in System.Enum.GetValues(typeof(BuildingType)))
            {
                var s = BuildingStats.For(type);
                Assert.Greater(s.production, 0f);
                Assert.Greater(s.capacity, 0);
                Assert.Greater(s.defense, 0f);
            }
        }
    }
}
