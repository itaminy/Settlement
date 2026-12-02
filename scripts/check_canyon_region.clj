(require '[settlement.canyon-system :as system]
         '[settlement.desert-canyon :as canyon]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as rendering])

(let [{:keys [field walls walkable lifts depths pits]} layout/canyon-region
      objects layout/initial-objects
      prior (with-redefs [system/active? (constantly false)] (layout/generate-world 592321))
      resources #(into {} (filter (comp #{:tree :stone} val)) %)
      lowlands (into #{} (for [cell (keys field) :when (not (objects cell))] cell))
      prior-reached (layout/reachable-cells (:objects prior) layout/spawn-position)
      reached (layout/reachable-cells objects layout/spawn-position)
      relief (count (filter (fn [[p h]] (or (> h 0.09) (depths p))) field))
      connected-depths (loop [seen #{[67 80]} frontier seen]
                         (let [next (into #{} (comp (mapcat layout/neighbors)
                                                    (filter depths) (remove seen)) frontier)]
                           (if (seq next) (recur (into seen next) next) seen)))]
  (assert (= (set (filter system/region? (landscape/cells))) (set (keys field))))
  (assert (<= 0.75 (/ relief (double (count field))) 0.80))
  (assert (>= (count connected-depths) (* 0.95 (count depths))))
  (assert (every? #(= :terrain-blocked (objects %)) pits))
  (doseq [{[x y] :at :keys [radius] :or {radius 1}} system/bridges]
    (assert (every? walkable (for [dx (range (- (inc radius)) (+ radius 2))] [(+ x dx) y])))
    (doseq [bank-y [(dec y) (inc y)]]
      (assert (>= (count (filter pits (for [dx (range (- radius) (inc radius))]
                                       [(+ x dx) bank-y]))) 2)))
    (assert (>= (count (filter depths (for [dx (range (- radius) (inc radius))] [(+ x dx) y]))) 4)))
  (assert (= (resources (:objects prior)) (resources objects)))
  (assert (= layout/mountain-region (:mountain-region prior)))
  (assert (= (remove system/region? (sort (:roads prior)))
             (remove system/region? (sort layout/road-cells))))
  (assert (= lowlands walkable) (remove walkable lowlands))
  (assert (every? #(= :terrain-blocked (objects %)) walls))
  (assert (every? walkable (concat system/portal (keys lifts) canyon/bridges (:camps canyon/model))))
  (assert (every? walls system/arch-supports))
  (doseq [[p _] (resources objects) :when (some prior-reached (layout/neighbors p))]
    (assert (some reached (layout/neighbors p)) p))
  (doseq [[cell lift] lifts, adjacent (filter walkable (layout/neighbors cell))]
    (assert (<= (abs (- lift (layout/surface-lift adjacent))) 6) [cell adjacent]))
  (doseq [oasis landscape/oasis-sites
          :let [[x y] oasis
                near (for [u (range (- x 7) (+ x 8)) v (range (- y 6) (+ y 7))] [u v])]]
    (assert (some landscape/water-blocks near))
    (assert (some walkable (remove landscape/wet-cells near)))
    (assert (not-any? walls (filter canyon/oasis-margin? near))))
  (assert (nil? (:canyon-region (layout/generate-world 24))))
  (let [camera {:x 5200 :y 5160 :width 500 :height 420}
        player {:x 85 :y 82 :team :blue}
        prepared (rendering/prepare-viewport nil objects camera rendering/game-scenery)
        background (rendering/render-viewport nil {} camera {} prepared)
        actor (rendering/render-viewport nil {1 player} camera {} prepared)
        changed (fn [x y] (not= (.getRGB background x y) (.getRGB actor x y)))]
    (assert (some true? (for [x (range 180 230 2) y (range 80 170 2)] (changed x y)))
            "The arch rock beside the player should fade")
    (assert (not-any? true? (for [x (range 425 490 4) y (range 20 390 4)] (changed x y)))
            "The distant rock should retain its opacity"))
  (println {:cells (count field) :walls (count walls) :walkable (count walkable)
            :relief-cells relief :connected-depths (count connected-depths) :depths (count depths)
            :walkable-slopes (count (filter #(> (field %) 0.35) walkable))
            :walkable-gorge-floor (count (filter #(<= 0.09 (field %) 0.35) walkable))
            :pits (count (:pits layout/canyon-region))
            :oases (count landscape/oasis-sites) :resources (count (resources objects))}))
