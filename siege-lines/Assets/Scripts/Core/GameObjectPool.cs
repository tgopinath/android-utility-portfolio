using System;
using System.Collections.Generic;
using UnityEngine;

namespace SiegeLines.Core
{
    /// <summary>Reuses GameObjects (effects, labels, line renderers) instead of Instantiate/Destroy.</summary>
    public class GameObjectPool
    {
        readonly Stack<GameObject> free = new Stack<GameObject>();
        readonly Func<GameObject> create;
        readonly Transform parent;

        public GameObjectPool(Transform parent, Func<GameObject> create, int prewarm = 0)
        {
            this.parent = parent;
            this.create = create ?? throw new ArgumentNullException(nameof(create));
            for (int i = 0; i < prewarm; i++)
            {
                var go = Make();
                go.SetActive(false);
                free.Push(go);
            }
        }

        GameObject Make()
        {
            var go = create();
            go.transform.SetParent(parent, false);
            return go;
        }

        public GameObject Get()
        {
            GameObject go = null;
            while (free.Count > 0 && go == null) go = free.Pop(); // skip destroyed entries
            if (go == null) go = Make();
            go.SetActive(true);
            return go;
        }

        public void Release(GameObject go)
        {
            if (go == null) return;
            go.SetActive(false);
            go.transform.SetParent(parent, false);
            free.Push(go);
        }
    }
}
