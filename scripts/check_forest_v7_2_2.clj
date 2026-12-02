(require '[settlement.config :as config]
         '[settlement.layout :as layout]
         '[settlement.landscape :as landscape]
         '[settlement.rendering :as renderer])

(let [objects layout/initial-objects
      camera {:x 0 :y 0 :width 6400 :height 3136}
      reached (layout/reachable-cells objects layout/spawn-position)
      layers (renderer/scene-sprites objects camera renderer/game-scenery)
      saplings (filter :woodland-sapling? layers)
      trees (filter #(and (some? (:forest-v2-variant %)) (not (:woodland-sapling? %))) layers)
      understory (filter :understory-variant layers)
      assets (set (map :forest-v2-variant trees))]
  (assert config/forest-integrated?)
  (assert (= assets (set (range 27))) assets)
  (assert (= 36 (count (set (map :understory-variant understory)))))
  (assert (= 806 (count (filter (comp #{:tree :stone} val) objects))))
  (assert (= 5948 (count reached)))
  (assert (= -1213166418 (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])))
  (doseq [{p :position} (concat saplings understory)]
    (assert (and (reached p) (not (layout/road-cells p)) (not (landscape/wet-cells p))) p))
  (doseq [{[x y :as p] :position depth :foot-y} trees]
    (assert (= :tree (objects p)) p)
    (assert (<= (* y 64) depth (dec (* (inc y) 64))) [x y depth]))
  (let [{[x y :as p] :position} (first (remove #(renderer/game-scenery (:position %)) trees))
        camera {:x (* x 64) :y (* y 64) :width 64 :height 64}]
    (assert (not-any? #(and (= p (:position %)) (:forest-v2-variant %))
                      (renderer/scene-sprites (dissoc objects p) camera renderer/game-scenery))))
  (println {:trees (count trees) :tree-variants (count assets) :saplings (count saplings)
            :understory (count understory) :reachable (count reached) :blocked (count objects)}))

(let [image (java.awt.image.BufferedImage. 64 64 java.awt.image.BufferedImage/TYPE_INT_ARGB)
      graphics (.createGraphics image)
      opacity (ns-resolve 'settlement.rendering 'canopy-opacity)
      sample (fn [x feet] (opacity image 0 0 64 64 64 [{:x x :y 32 :foot-y feet}]))]
  (.setColor graphics java.awt.Color/BLACK)
  (.fillRect graphics 0 0 64 64)
  (.dispose graphics)
  (assert (> (sample -20 50) (sample -7 50) (sample 32 50)))
  (assert (= 1.0 (sample 32 65) (sample 85 50))))
