(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_buildings_visual_v2_1.clj")
  (load-file "scripts/benchmark_ui_v1.clj"))

(let [options (set *command-line-args*)
      old? (options "--v20")
      start (System/nanoTime)
      _ @(if old? v20-models v21-models)
      atlas-ms (/ (- (System/nanoTime) start) 1e6)
      scenes (if old? scene-specs v21-scenes)
      ids (if old? ["07-developed" "11-fortified"] ["09-developed" "13-fortified"])
      sizes (cond
              (options "--1080") [[1920 1080]]
              (options "--1440") [[2560 1440]]
              :else [[1280 720] [1920 1080] [2560 1440]])
      with-preview (if old? with-building-preview with-v21)]
  (with-preview
    (fn []
      (SwingUtilities/invokeAndWait
       (fn []
         (doseq [id ids
                 :let [[_ center :as spec] (first (filter #(= id (first %)) scenes))]
                 [w h] sizes]
           (show-placements! (:placements ((if old? settlement-state v21-state) spec)))
           (println (assoc (benchmark w h center render/game-scenery 200 true true)
                           :scene id :atlas-ms atlas-ms))))))))
(shutdown-agents)
