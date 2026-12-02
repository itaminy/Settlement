(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))

(require '[settlement.forest-library :as integrated]
         '[settlement.landscape :as landscape])

(assert config/forest-integrated?)

(defn stand-center [layers species]
  (let [positions (vec (for [{id :forest-v2-variant p :position} layers
                             :when (and id (= species (quot id 3)))]
                         p))]
    (first (sort-by (fn [[x y :as p]]
                      [(- (count (filter (fn [[a b]] (and (<= (abs (- a x)) 7)
                                                          (<= (abs (- b y)) 4)))
                                         positions))) p])
                    positions))))

(let [folder (io/file "docs/previews/world_v7_2_2")
      under (or (demo-canopy-cell) (throw (ex-info "No tree overlap" {})))
      layers (render/scene-sprites layout/initial-objects {:x 0 :y 0 :width 6400 :height 3136}
                                   render/game-scenery)
      scenes [["07-oak" [13 37] [13 38]]
              ["08-birch" (stand-center layers 1) nil]
              ["09-pine" (stand-center layers 5) nil]
              ["10-spruce" (stand-center layers 6) nil]
              ["11-mixed" [73 7] [73 7]]
              ["12-clearing" [8 28] nil]
              ["13-trail" [12 16] nil]
              ["14-camp" [18 18] nil :camp]
              ["15-edge" [55 28] nil]
              ["16-shore" [52 9] nil]
              ["17-under-canopy" under under]
              ["18-shadows" [14 36] nil]]]
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | World V7.2.2" scenes nil))
    (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                           ["02-northwest" [0 0 3200 3200]]
                           ["03-northeast" [3200 0 6400 3200]]]]
      (overview! name bounds))
    (save-catalog! "04-trees" @integrated/v2-trees 9 152
                   (vec (for [species species-names age age-names] (str species " / " age))))
    (save-catalog! "05-understory" @integrated/v2-props 9 80 [])
    (save-catalog! "06-surfaces" @integrated/v2-soil 6 117 [])
    (let [image (ImageIO/read (io/file folder "01-world.png"))
          g (.createGraphics image)]
      (try
        (doseq [[x y :as p] (keys layout/initial-objects)]
          (.setColor g (if (landscape/wet-cells p) (Color. 25 101 154 151) (Color. 93 38 34 151)))
          (.fillRect g (* x 16) (* y 16) 16 16))
        (finally (.dispose g)))
      (ImageIO/write image "png" (io/file folder "19-collisions.png")))
    (comparison! folder "20-comparison" 2
                 [["../world_v7_1_final/04-deciduous" "V7.1.4"]
                  ["../world_v7_2_1/07-deciduous" "V7.2.1"]
                  ;; The preview comparison is divided into three 640px panels.
                  ["../forest_visual_v2/03-leaf-comparison" "Forest Visual V2" [1280 24 640 360]]
                  ["07-oak" "V7.2.2"]])))
(shutdown-agents)
