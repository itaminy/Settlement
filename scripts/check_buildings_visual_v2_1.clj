(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_buildings_visual_v2_1.clj"))

(assert (= "7.2" config/visual-profile))
(assert (= -1213166418 (hash [layout/initial-objects layout/road-cells layout/mountain-region layout/canyon-region])))
(assert (= (set (keys @v20-models)) (set (keys @v21-models))))
(doseq [[id old] @v20-models]
  (assert (= (select-keys old [:footprint :entry :module-step :teams])
             (select-keys (@v21-models id) [:footprint :entry :module-step :teams])) id))
(let [pages (into {} (for [page (distinct (map :page (vals @v21-models)))]
                       [page (ImageIO/read
                               (io/resource (str "images/buildings_visual_v2_1/atlas-" page ".png")))]))]
  (doseq [{:keys [id page bounds ^BufferedImage image]} (vals @v21-models)
          :let [[x y w h] bounds
                ^ints source (.getRGB ^BufferedImage (pages page) x y w h nil 0 w)
                ^ints cached (.getRGB image 0 0 w h nil 0 w)]]
    (dotimes [i (alength source)]
      (let [expected (aget source i)
            actual (aget cached i)]
        (assert (if (zero? (bit-and expected 0xff000000))
                  (zero? (bit-and actual 0xff000000))
                  (= expected actual))
                (str "Atlas pixel mismatch for " id))))))
(with-v21
  (fn []
    (let [spec (first (filter #(= "18-depth" (first %)) v21-scenes))
          {:keys [objects players placements]} (v21-state spec)
          camera (render/camera {:x 25 :y 25} 1920 946)
          [front behind] (sort-by :id (render/player-markers players))
          [house] (structure-layers (first placements))]
      (show-placements! placements)
      (let [layers (render/scene-sprites objects camera render/game-scenery)]
        (assert (some #{house} layers))
        (assert (apply <= (map :foot-y layers)))
        (assert (< (:foot-y behind) (:foot-y house) (:foot-y front)))))
    (doseq [id ["timber-gate" "reinforced-gate" "stone-gate"]]
      (let [gate (visual-layer id (* 24 64) (* 43 64))
            camera (render/camera {:x 24 :y 43} 1920 946)
            actors (actors [[24 41] [24 44]])
            [behind front] (sort-by :id (render/player-markers actors))]
        (show-placements! [[id (* 24 64) (* 43 64)]])
        (assert (some #{gate} (render/scene-sprites layout/initial-objects camera render/game-scenery)))
        (assert (:building? gate))
        (assert (< (:foot-y behind) (:foot-y gate) (:foot-y front)))))))
(println {:sprites (count @v21-models) :world-hash -1213166418 :depth :verified})
(shutdown-agents)
