(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_world_v7_3_2.clj")
  (load-file "scripts/benchmark_ui_v1.clj"))

(let [sizes (if (some #{"--1080"} *command-line-args*)
              [[1920 1080]]
              [[1280 720] [1920 1080] [2560 1440]])]
 (SwingUtilities/invokeAndWait
  (fn []
   (doseq [[district center] [[:square [82 11]] [:gate [76 22]]]
           [w h] sizes]
     (println (assoc (benchmark w h center render/game-scenery 200 true true)
                     :district district :profile config/visual-profile))))))
(shutdown-agents)
