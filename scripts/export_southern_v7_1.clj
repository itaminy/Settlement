(require '[clojure.string :as str]
         '[settlement.layout :as layout]
         '[settlement.landscape :as landscape])

(assert layout/southern-field "Launch with settlement.world.version=7.1")
(println "x,y,kind,height,blocked")
(doseq [[x y :as cell] (landscape/cells)
        :let [{:keys [kind height blocked]} (get layout/southern-field cell {:kind :protected :height 0})
              kind (if (and (not blocked) (= :canyon kind)
                            (#{:swamp :conifer :deciduous} (landscape/biome cell)))
                     :protected kind)]]
  (println (str/join "," [x y (name kind) height (if blocked 1 0)])))
