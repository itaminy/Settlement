(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_biome_polish.clj"))

(def release-scenes
  [["04-deciduous" [13 37] [13 38]] ["05-conifer" [38 37] [37 37]]
   ["06-mixed-forest" [73 7] [73 7]] ["07-plains" [57 23] nil]
   ["08-marsh" [66 56] nil] ["10-mountain-valley" [13 63] nil]
   ["11-snowy-peaks" [17 88] nil] ["12-south-scree" [20 96] nil]
   ["13-mountain-water" [29 68] nil] ["15-long-gorges" [79 69] nil]
   ["16-gorge-branches" [73 71] nil]
   ["17-suspension" [67 80] [67 80]] ["18-stone-bridge" [83 90] [83 90]]
   ["19-oasis-east" [90 79] nil] ["20-oasis-west" [76 88] nil]
   ["21-desert-props" [61 72] nil] ["22-land-transition" [59 68] nil]
   ["23-game-interface" [25 25] nil :gameplay]])

(let [folder (io/file "docs/previews/world_v7_1_final")]
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | World V7.1" release-scenes nil))
    (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                           ["02-northwest" [0 0 3200 3200]]
                           ["03-northeast" [3200 0 6400 3200]]
                           ["09-mountains" [0 3200 3200 6400]]
                           ["14-desert" [3328 3520 6400 6400]]]]
      (overview! name bounds))
    (comparison! folder "25-compare-v70" 2
                 [["../world_v7_0/map-overview" "World V7.0"]
                  ["01-world" "World V7.1 final"]])
    (comparison! folder "26-compare-v713" 2
                 [["../world_v7_1_3/01-world" "World V7.1.3"]
                  ["01-world" "World V7.1 final"]])
    (let [image (ImageIO/read (io/file folder "01-world.png"))
          g (.createGraphics image)]
      (try
        (doseq [[cells color] [[(:walls layout/mountain-region) (java.awt.Color. 95 135 174 130)]
                               [(:walls layout/canyon-region) (java.awt.Color. 164 58 31 130)]
                               [(:pits layout/canyon-region) (java.awt.Color. 42 25 34 180)]
                               [(:decks layout/canyon-region) (java.awt.Color. 255 225 139)]]
                [x y] cells]
          (.setColor g color)
          (.fillRect g (* x 16) (* y 16) 16 16))
        (finally (.dispose g)))
      (ImageIO/write image "png" (io/file folder "24-collisions.png")))))
(shutdown-agents)
