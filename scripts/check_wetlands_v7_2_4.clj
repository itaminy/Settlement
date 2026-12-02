(require '[settlement.config :as config]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as renderer]
         '[settlement.wetlands :as wetlands])

(let [objects layout/initial-objects
      reached (layout/reachable-cells objects layout/spawn-position)
      cells (landscape/cells)
      layers (renderer/scene-sprites objects {:x 0 :y 0 :width 6400 :height 3648}
                                     renderer/game-scenery)
      shrubs (filter #(contains? % :wetland-variant) layers)
      pads (keep (ns-resolve 'settlement.wetlands 'water-site) cells)
      regions (frequencies (keep (ns-resolve 'settlement.wetlands 'dominant) cells))]
  (assert config/wetlands?)
  (assert (= [5948 4052] [(count reached) (count objects)]))
  (assert (= 806 (count (filter (comp #{:tree :stone} val) objects))))
  (assert (= -1213166418 (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])))
  (doseq [{p :position :as plant} shrubs]
    (assert (and (wetlands/local? p) (reached p)
                 (not (landscape/wet-cells p)) (not (layout/road-cells p))
                 (not (landscape/bridge-cells p))
                 (< (+ (:y plant) (:height plant)) 3649)) p))
  (doseq [{p :pos} pads]
    (assert (and (landscape/water-blocks p)
                 (= [0 0 0 0] (landscape/shore-masks p))) p))
  (println {:plants (count shrubs) :land-variants (count (set (map :wetland-variant shrubs)))
            :water-plants (count pads) :surface-cells regions :resources 806 :geometry -1213166418}))
