(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_buildings_visual_v2.clj"))

(let [objects layout/initial-objects
      hash-before (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])
      state (settlement-state (first (filter #(= "17-depth" (first %)) scene-specs)))
      camera (render/camera {:x 25 :y 25} 1920 946)
      base (render/scene-sprites objects camera render/game-scenery)
      [house] (structure-layers (first (:placements state)))
      [foreground background] (map :foot-y (sort-by :id (render/player-markers (:players state))))]
  (assert (= "7.2" config/visual-profile))
  (assert (= -1213166418 hash-before))
  (let [pages (into {} (for [page (set (map :page (vals @visual-models)))]
                         [page (ImageIO/read (io/resource (str "images/buildings_visual_v2/atlas-" page ".png")))]))]
    (doseq [{:keys [id page bounds image]} (vals @visual-models)
            :let [[x y w h] bounds
                  ^ints reference (.getRGB ^BufferedImage (pages page) x y w h nil 0 w)
                  ^ints cached (.getRGB ^BufferedImage image 0 0 w h nil 0 w)]]
      (assert (every? (fn [i]
                        (let [pixel (aget reference i)]
                          (if (zero? (unsigned-bit-shift-right (bit-and pixel 0xffffffff) 24))
                            (zero? (bit-and 0xff000000 (aget cached i)))
                            (= pixel (aget cached i)))))
                      (range (alength reference)))
              (str "Atlas cache changed pixels for " id))))
  (assert (< background (:foot-y house) foreground))
  (with-building-preview
    (fn []
      (show-placements! (:placements state))
      (let [layers (render/scene-sprites objects camera render/game-scenery)]
        (assert (some #(= house %) layers))
        (assert (apply <= (map :foot-y layers)))
        (assert (= (count base) (count (remove :model layers)))))))
  (assert (= base (render/scene-sprites objects camera render/game-scenery)))
  (assert (= [71 14] (:module-step (@visual-models "stone-wall--straight"))))
  (let [[neutral] (structure-layers ["hut" 0 0])
        [blue banner-b] (structure-layers ["hut" 0 0 :blue])
        [red banner-r] (structure-layers ["hut" 0 0 :red])]
    (assert (= neutral blue red))
    (assert (not= (:model banner-b) (:model banner-r))))
  (println {:atlas-sprites (count @visual-models) :geometry hash-before :depth :verified}))
(shutdown-agents)
