(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7_3_1.clj")
  (load-file "scripts/benchmark_ui_v1.clj"))

(let [{:keys [settled fence]} (architecture-fixture)]
  (with-redefs [layout/initial-objects (:objects settled)]
    (SwingUtilities/invokeAndWait
     (fn []
       (doseq [[scene center] [[:settlement [26 24]] [:fences fence]]
               [w h] [[1280 720] [1920 1080] [2560 1440]]]
         (println (assoc (benchmark w h center render/game-scenery 200 true true)
                         :scene scene :profile config/visual-profile)))))))
(shutdown-agents)
