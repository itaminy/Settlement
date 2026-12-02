(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7.clj"))

(let [source (io/file (or (first *command-line-args*) ".settlement/m711-region/southwest.png"))
      baked (ImageIO/read source)
      old-ground (ns-resolve 'settlement.rendering 'draw-ground!)
      old-base (ns-resolve 'settlement.rendering 'draw-mountain!)
      old-front (ns-resolve 'settlement.rendering 'mountain-front)
      old-study @old-front
      normal @old-ground
      boundary (* 50 config/tile-size)
      world-height (* config/world-height config/tile-size)
      world-width (* config/world-width config/tile-size)
      proposed (:objects (layout/mountain-region-plan
                          (with-redefs [settlement.mountain-system/enabled? false]
                            (layout/generate-objects))))
      scenery (assoc-in render/game-scenery [:terrain-relief :scene] :canyon)
      clipped (fn [graphics [x y w h] draw]
                (let [g (.create graphics)]
                  (try (.clipRect g x y w h) (draw g) (finally (.dispose g)))))
      ground (fn [graphics objects camera]
               (doseq [rect [[0 0 boundary boundary]
                             [boundary 0 (- world-width boundary) world-height]]
                       :when (render/intersects? camera (zipmap [:x :y :width :height] rect))]
                 (clipped graphics rect #(normal % objects camera)))
               (let [rect [0 boundary boundary (- world-height boundary)]]
                 (when (render/intersects? camera (zipmap [:x :y :width :height] rect))
                   (clipped graphics rect
                            (fn [g]
                              (render/draw-ground-layers! g objects camera)
                              (.drawImage g baked -64 (- boundary 64) 3328 3328 nil))))))]
  (binding [*output* (io/file ".settlement/m711-region-swing")]
    (with-redefs-fn {old-ground ground old-base (fn [_ _])
                     old-front (fn [camera] (filter #(= :mountain-camp (:kind %)) (old-study camera)))
                     #'render/game-scenery scenery
                     #'layout/initial-objects proposed}
      #(capture-scenes! "Settlement | southwest projection"
                        [["north-spurs" [17 58] nil]
                         ["mountain-lake" [27 71] nil]
                         ["south-ridge" [22 92] nil]]
                        #{}))))
(shutdown-agents)
