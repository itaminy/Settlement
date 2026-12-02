(require '[settlement.layout :as layout]
         '[settlement.landscape :as landscape]
         '[settlement.desert-canyon :as canyon])

(let [{:keys [field walls lifts depths]} layout/canyon-region]
  (when-not field
    (throw (ex-info "Select World 7.1.2 or 7.1.3 and seed 592321" {})))
  (println "x,y,height,wall,protected,lift,depth,wet")
  (doseq [[[x y :as p] height] (sort-by key field)]
    (println (str x "," y "," height "," (if (walls p) 1 0) ","
                  (if (or (landscape/wet-cells p) (canyon/oasis-margin? p)
                          (canyon/near-bridge? p) (layout/initial-objects p)) 1 0)
                  "," (get lifts p 0) "," (get depths p 0)
                  "," (if (landscape/wet-cells p) 1 0)))))
