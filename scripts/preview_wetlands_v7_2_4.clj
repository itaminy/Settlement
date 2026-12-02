(binding [*command-line-args* ["--library"]]
  (load-file "scripts/preview_forest_visual_v2.clj"))

(require '[settlement.wetlands :as wetlands]
         '[settlement.landscape :as landscape])

(defn reeds-cell []
  (first (for [p (near [66 53] 8)
               :let [id (:wetland-variant (wetlands/placement p))]
               :when (and id (< id 8) (not (layout/initial-objects p)))]
           p)))

(let [reference? (some #{"--reference"} *command-line-args*)
      folder (io/file (if reference? ".settlement/v724-reference" "docs/previews/world_v7_2_4"))
      reeds (when-not reference? (reeds-cell))
      trail (first (filter #(and (layout/road-cells %) (nil? (layout/initial-objects %))) (near [68 55] 5)))
      scenes [["07-marsh" [66 54] nil]
              ["08-reed-beds" [69 51] nil]
              ["09-open-water" [65 51] nil]
              ["10-riverbank" [46 16] nil]
              ["11-lakebank" [55 48] nil]
              ["12-forest-transition" [72 50] nil]
              ["13-plains-transition" [60 51] nil]
              ["14-bridge" [49 36] nil]
              ["15-actor-in-reeds" reeds reeds]
              ["16-marsh-trail" [68 55] trail]]]
  (assert (or reference? (and config/wetlands? reeds trail)))
  (.mkdirs folder)
  (binding [*output* folder]
    (with-redefs [capture! capture-canyon!]
      (capture-scenes! "Settlement | Wetlands & Riverbanks" scenes
                       (when reference? #{"07-marsh" "14-bridge"})))
    (when-not reference?
      (doseq [[name bounds] [["01-world" [0 0 6400 6400]]
                             ["02-northwest" [0 0 3200 3200]]
                             ["03-northeast" [3200 0 6400 3200]]]]
        (overview! name bounds))
      (save-catalog! "04-surfaces" @wetlands/ground 8 103 [])
      (save-catalog! "05-vegetation" @wetlands/vegetation 8 96 [])
      (save-catalog! "06-water-plants" @wetlands/water-plants 5 102 [])
      (comparison! folder "17-comparison" 2
                   [["../../../.settlement/v724-reference/07-marsh" "V7.2.3"]
                    ["07-marsh" "V7.2.4"]
                    ["../world_v7_2_3/18-bridge" "V7.2.3"]
                    ["14-bridge" "V7.2.4"]]))))
(shutdown-agents)
