(require '[settlement.config :as config]
         '[settlement.layout :as layout]
         '[settlement.landscape :as landscape]
         '[settlement.meadows :as meadows]
         '[settlement.rendering :as renderer])

(let [objects layout/initial-objects
      reached (layout/reachable-cells objects layout/spawn-position)
      scene (renderer/scene-sprites objects {:x 0 :y 0 :width 6400 :height 3200}
                                    renderer/game-scenery)
      plants (filter :meadow-variant scene)
      area (filter meadows/surface? (landscape/cells))
      trees (filter #(and (:forest-v2-variant %) (:resource-tree? %)) scene)]
  (assert config/meadows?)
  (assert (= [5948 4052] [(count reached) (count objects)]))
  (assert (= 806 (count (filter (comp #{:tree :stone} val) objects))))
  (assert (= -1213166418 (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])))
  (assert (= 535 (count trees)))
  (assert (= 27 (count (set (map :forest-v2-variant trees)))))
  (doseq [{p :position} plants]
    (assert (and (reached p) (meadows/surface? p) (not (objects p))
                 (not (layout/road-cells p))
                 (not-any? landscape/wet-cells (layout/neighbors p))) p))
  (println {:cells (count area) :vegetation (count plants)
            :visible-variants (count (set (map :meadow-variant plants)))
            :forest-resource-trees (count trees) :server-hash -1213166418}))
