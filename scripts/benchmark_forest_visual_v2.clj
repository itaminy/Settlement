(load-file "scripts/forest_visual_v2.clj")

(with-forest-v2
  #(binding [*command-line-args* (into ["forest-overhaul" "--preload"] *command-line-args*)]
     (load-file "scripts/benchmark_ui_v1.clj")))
