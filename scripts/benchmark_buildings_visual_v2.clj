(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_buildings_visual_v2.clj")
  (load-file "scripts/benchmark_ui_v1.clj"))

(let [demo? (not (some #{"--baseline"} *command-line-args*))
      started (System/nanoTime)
      _ (when demo? @visual-models)
      atlas-ms (if demo? (/ (- (System/nanoTime) started) 1e6) 0.0)]
  (with-building-preview
    (fn [] (SwingUtilities/invokeAndWait
      (fn []
        (doseq [id ["07-developed" "11-fortified"]
                :let [[_ center :as spec] (first (filter #(= id (first %)) scene-specs))
                      state (when demo? (settlement-state spec))
                      _ (show-placements! (when demo? (:placements state)))]
                [w h] [[1280 720] [1920 1080] [2560 1440]]]
          (println (assoc (benchmark w h center render/game-scenery 200 true true)
                          :scene id :demo? demo? :atlas-ms atlas-ms))))))))
(shutdown-agents)
