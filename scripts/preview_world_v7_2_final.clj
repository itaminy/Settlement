(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))

(require '[settlement.wetlands :as wetlands])

(let [reference? (some #{"--reference"} *command-line-args*)
      folder (io/file (if reference? (str ".settlement/preview-" config/visual-profile)
                          "docs/previews/world_v7_2_final"))
      canopy (when config/final-polish? (demo-canopy-cell))
      reeds (first (for [p (near [66 53] 8)
                         :let [id (:wetland-variant (wetlands/placement p))]
                         :when (and id (< id 8) (not (layout/initial-objects p)))]
                     p))
      scenes [["04-deciduous" [13 37] [13 38]]
              ["05-conifer" [38 37] [37 37]]
              ["06-mixed" [73 7] [73 7]]
              ["07-plains" [57 23] nil]
              ["08-flowering-meadow" [59 27] nil]
              ["09-forest-edge" [55 28] nil]
              ["10-marsh" [66 54] nil]
              ["11-reeds" [69 51] nil]
              ["12-riverbank" [46 16] nil]
              ["13-lake" [54 47] nil]
              ["14-waterfall" [(settlement.landscape/river-center 43) 43] nil]
              ["15-bridge" [49 36] nil]
              ["16-mountains" [27 74] nil]
              ["17-snowy-peaks" [17 88] nil]
              ["18-canyon" [79 72] nil]
              ["19-oasis" [90 79] nil]
              ["20-marsh-canyon" [67 57] nil]
              ["21-under-canopy" (or canopy [13 37]) canopy]
              ["22-among-plants" (or reeds [66 54]) reeds]
              ["23-settlement" [33 25] nil]]]
  (assert (or reference? (and config/final-polish? canopy reeds)))
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | World V7.2" scenes (when reference? #{"10-marsh"})))
    (when-not reference?
      (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                             ["02-northwest" [0 0 3200 3200]]
                             ["03-northeast" [3200 0 6400 3200]]]]
        (overview! name bounds))
      (comparison! folder "24-comparison" 3
                   [["../../../.settlement/preview-7.1.4/10-marsh" "V7.1.4"]
                    ["../world_v7_2_4/07-marsh" "V7.2.4"]
                    ["10-marsh" "World V7.2 Final"]]))))
(shutdown-agents)
