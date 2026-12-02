(require '[settlement.layout :as layout]
         '[settlement.mountain-system :as mountains]
         '[settlement.massive-mountain :as legacy])

(let [protected #{[4 74] [20 80] [32 96]}
      field (mountains/geography protected)]
  (assert (= 2500 (count field)))
  (assert (= field (mountains/geography protected)))
  (assert (every? #(= {:height 0.0 :protected? true}
                      (select-keys (field %) [:height :protected?]))
                  protected))
  (assert (< (:height (field [5 74])) (:height ((mountains/geography #{}) [5 74]))))
  (assert (some (fn [[[x _] {:keys [height]}]] (and (zero? x) (> height 4))) field))
  (assert (some (fn [[[_ y] {:keys [height]}]] (and (= 99 y) (> height 4))) field)))

(let [baseline (with-redefs [mountains/enabled? false]
                 (layout/generate-world 592321))
      before (:objects baseline)
      reached (layout/reachable-cells before layout/spawn-position)]
  (let [{:keys [objects field relocations]} (layout/mountain-region-plan before)]
    (assert (seq relocations))
    (assert (= (frequencies (vals before)) (frequencies (vals objects))))
    (assert (= (remove (comp mountains/southwest? key) (sort-by key before))
               (remove (comp mountains/southwest? key) (sort-by key objects))))
    (assert (every? (fn [[from to]] (and (= (before from) (objects to))
                                         (:protected? (field to))))
                    relocations))
    (println {:relocations (count relocations)
              :coverage (count (filter #(>= (:height %) 0.1) (vals field)))}))
  (assert (= 27 (count @mountains/library)))
  (let [world (layout/generate-world 592321)
        {:keys [stairs walls walkable relocations arch]} (:mountain-region world)
        after (:objects world)
        accessible (layout/reachable-cells after layout/spawn-position)]
    (assert (= (:mountain-region world) layout/mountain-region))
    (assert (= 2 (count stairs)))
    (assert (= 87 (count relocations)))
    (assert (= 8 (count @mountains/additions)))
    (assert (= arch mountains/arch-site))
    (let [[id anchor] arch
          {:keys [cells portal clearance]} (get @mountains/additions id)]
      (assert (>= clearance 2))
      (assert (every? walls (mountains/translate anchor cells)))
      (assert (every? accessible (mountains/translate anchor portal))))
    (assert (every? accessible legacy/camps))
    (doseq [[x y] mountains/valley-clearings
            dx [0 1] dy [0 1]]
      (assert (accessible [(+ x dx) (+ y dy)])))
    (doseq [[id anchor] mountains/polish-sites]
      (assert (every? walls (mountains/translate anchor (:cells (get @mountains/additions id))))))
    (assert (= after (layout/generate-objects)))
    (assert (every? #(= :terrain-blocked (after %)) walls))
    (assert (every? accessible walkable))
    (assert (not-any? walls (:roads world)))
    (assert (not-any? walls (:bridge-cells world)))
    (doseq [[old new] relocations]
      (assert (= (before old) (after new)))
      (assert (some accessible (layout/neighbors new))))
    (let [stairs-edges (into #{} (mapcat #(map set (partition 2 1 (:steps %)))) stairs)]
      (doseq [p walkable, q (layout/neighbors p)
              :when (and (accessible q) (not (stairs-edges #{p q})))]
        (assert (< (abs (- (layout/surface-lift p) (layout/surface-lift q))) 35)
                [p q :off-stair-rise])))
    (assert (every? (fn [[p kind]]
                      (or (not (#{:tree :stone} kind))
                          (not-any? reached (layout/neighbors p))
                          (some accessible (layout/neighbors (get relocations p p)))))
                    before))
    (doseq [{:keys [steps platform]} stairs]
      (assert (every? accessible (concat steps platform)))
      (assert (apply < (map layout/surface-lift steps)))
      (assert (= #{(first steps) (peek steps)}
                 (set (for [cell steps
                            :when (some #(and (accessible %) (not ((set steps) %)))
                                        (layout/neighbors cell))]
                        cell)))))
    (println {:stairways (count stairs) :walls (count walls)
              :region-walkable (count walkable) :reachable (count accessible)})))
