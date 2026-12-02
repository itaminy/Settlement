(require '[clojure.string :as str] '[settlement.layout :as layout])

(let [{:keys [field]} (layout/mountain-region-plan layout/initial-objects)]
  (println "x,y,height,snow,protected")
  (doseq [[[x y] {:keys [height snow protected?]}] (sort-by key field)]
    (println (str/join "," [x y height snow (if protected? 1 0)]))))
