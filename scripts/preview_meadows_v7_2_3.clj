(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))

(require '[settlement.meadows :as meadows]
         '[settlement.landscape :as landscape])

(assert config/meadows?)

(defn meadow-scene [kind]
  (let [patches (vec (filter #(and (meadows/surface? %) (= kind (meadows/meadow-family %))) (landscape/cells)))
        priority (fn [[x y :as p]]
                   [(- (count (filter (fn [[u v]] (and (<= (abs (- x u)) 6)
                                                        (<= (abs (- y v)) 4)))
                                      patches)))
                    (abs (- y 24)) p])]
    (first (sort-by priority patches))))

(let [folder (io/file "docs/previews/world_v7_2_3")
      tall (meadow-scene :tall)
      actor (first (filter #(<= 5 (get (meadows/placement %) :meadow-variant -1) 9) (near tall 6)))
      stages [["06-open" [57 23] nil]
              ["07-flowering" (meadow-scene :flowers) nil]
              ["08-tall-grass" tall nil]
              ["09-dry" (meadow-scene :dry) nil]
              ["10-deciduous-floor" [13 37] [13 38]]
              ["11-conifer-floor" [38 37] [37 37]]
              ["12-mixed" [73 7] [73 7]]
              ["13-edge" [55 28] nil]
              ["14-clearing" [8 28] nil]
              ["15-trail" [12 16] nil]
              ["16-main-road" [58 25] nil]
              ["17-junction" [22 24] nil]
              ["18-bridge" [49 36] nil]
              ["19-actor-in-grass" tall actor]
              ["20-construction" [25 25] nil :gameplay]]]
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | World V7.2.3" stages nil))
    (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                           ["02-northwest" [0 0 3200 3200]]
                           ["03-northeast" [3200 0 6400 3200]]]]
      (overview! name bounds))
    (save-catalog! "04-surfaces" @meadows/materials 6 116 [])
    (save-catalog! "05-vegetation" @meadows/plants 8 80 [])
    (comparison! folder "21-comparison" 2
                 [["../world_v7_2_2/07-oak" "V7.2.2" nil]
                  ["10-deciduous-floor" "V7.2.3" nil]
                  ["../world_v7_2_2/15-edge" "V7.2.2" nil]
                  ["13-edge" "V7.2.3" nil]])))
(shutdown-agents)
