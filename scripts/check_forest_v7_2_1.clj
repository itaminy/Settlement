(require '[settlement.config :as config]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.rendering :as renderer])

(let [objects layout/initial-objects
      reachable (layout/reachable-cells objects layout/spawn-position)
      camera {:x 0 :y 0 :width 6400 :height 3136}
      layers (renderer/scene-sprites objects camera renderer/game-scenery)
      saplings (filter :woodland-sapling? layers)
      undergrowth (filter :understory-variant layers)
      trees (filter :forest-variant layers)
      resources (filter (comp #{:tree :stone} val) objects)]
  (assert config/forest-overhaul?)
  (assert (= -1213166418 (hash [objects layout/road-cells layout/mountain-region layout/canyon-region])))
  (assert (= 806 (count resources)))
  (assert (= 5948 (count reachable)))
  (doseq [{p :position} (concat saplings undergrowth)]
    (assert (and (reachable p) (not (objects p)) (not (layout/road-cells p))
                 (not (landscape/wet-cells p)) (< (second p) 49))
            p))
  (println {:trees (count trees) :tree-variants (count (set (map :forest-variant trees)))
            :decorations (count undergrowth)
            :decorative-variants (count (set (map :understory-variant undergrowth)))
            :saplings (count saplings) :reachable (count reachable) :blocked (count objects)
            :resources (count resources)}))
