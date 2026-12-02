(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7.clj")
  (load-file "scripts/benchmark_ui_v1.clj"))

(let [developed (:objects (staged-state :gameplay))
      original layout/initial-objects
      compare? (some #{"--compare-raster"} *command-line-args*)
      selected (set (map keyword (remove #{"--compare-raster"} *command-line-args*)))
      scenes [[:forest [13 37]] [:plains [57 23]] [:square [82 11]]
              [:gate [76 22]] [:mountains [27 74]] [:canyon [79 72]]
              [:developed [25 25]] [:gate-repeat [76 22]]]]
  (SwingUtilities/invokeAndWait
   (fn []
     (doseq [[scene center] scenes :when (or (empty? selected) (selected scene))]
       (with-redefs [layout/initial-objects (if (= :developed scene) developed original)]
         (doseq [scale (if compare? [1 viewport/raster-scale] [viewport/raster-scale])]
           (println (assoc (benchmark 1920 1080 center rendering/game-scenery 200 true true scale)
                           :scene scene))))))))
(shutdown-agents)
