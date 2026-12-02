(require '[clojure.set :as set]
         '[settlement.config :as config]
         '[settlement.landscape :as landscape]
         '[settlement.layout :as layout]
         '[settlement.visual-v5 :as v5]
         '[settlement.visual-v6 :as v6]
         '[settlement.massive-mountain :as mountain]
         '[settlement.desert-canyon :as canyon]
         '[settlement.mountain-lake :as lake])

(defn stock [objects [ox oy]]
  (into {} (for [[[x y] kind] objects
                 :when (and (#{:tree :stone} kind) (<= (+ (abs (- x ox)) (abs (- y oy))) 7))]
             [[(- x ox) (- y oy)] kind])))

(defn visible-road-network [roads crossings]
  (binding [layout/road-cells roads landscape/bridge-cells crossings]
    (loop [frontier #{layout/spawn-position} visited frontier]
      (if (empty? frontier) visited
        (let [next (into #{} (for [p frontier n (layout/neighbors p)
                                   :when (and (not (visited n)) (layout/road-link? p n))]
                               n))]
          (recur next (into visited next)))))))

(defn- check-southern! [seed {:keys [objects roads wet-cells southern]} reached]
  (when (seq southern)
    (assert (every? (fn [[[x y :as p] {:keys [height blocked]}]]
                      (and (config/in-bounds? p)
                           (>= y 50)
                           (<= 0 height 100)
                           (or (not blocked)
                               (and (= :terrain-blocked (objects p))
                                    (not (roads p))
                                    (not (wet-cells p))))))
                    southern) [seed :southern-collision-contract])
    (doseq [kind [:mountain :canyon]]
      (let [region (for [[p cell] southern :when (= kind (:kind cell))] p)
            navigable (filter reached region)]
        (assert (seq region) [seed :missing-region kind])
        (assert (some #(:blocked (southern %)) region) [seed :missing-walls kind])
        (assert (some (fn [[x y]]
                        (every? #(and (reached %) (not (roads %))
                                      (= kind (:kind (southern %))))
                                [[x y] [(inc x) y] [x (inc y)] [(inc x) (inc y)]]))
                      navigable)
                [seed :southern-building-sites kind])
        (assert (some (fn [p] (and (#{:tree :stone} (objects p))
                                   (some reached (layout/neighbors p)))) region)
                [seed :southern-resource-access kind])))
    (doseq [[ox oy :as oasis] landscape/oasis-sites]
      (let [local? (fn [[x y]] (and (<= (abs (- x ox)) 6) (<= (abs (- y oy)) 6)))
            pool (loop [edge #{oasis} water edge]
                   (if (empty? edge)
                     water
                     (let [next (into #{} (comp (mapcat layout/neighbors)
                                                (filter local?) (filter wet-cells) (remove water))
                                      edge)]
                       (recur next (into water next)))))
            shore (into #{} (comp (mapcat layout/neighbors) (filter local?) (filter reached)) pool)
            quadrants (set (map (fn [[x y]] [(< x ox) (< y oy)]) shore))]
        (assert (wet-cells oasis) [seed :missing-oasis oasis])
        (assert (<= 3 (count quadrants)) [seed :oasis-access oasis shore])))))

(defn verify [seed]
  (let [start (System/nanoTime)
        {:keys [objects roads wet-cells bridges bridge-cells climate] :as model} (layout/generate-world seed)
        ms (/ (- (System/nanoTime) start) 1e6)
        reached (layout/reachable-cells objects layout/spawn-position)
        dry (set/difference (set (landscape/cells)) (set (keys objects)))
        blue (stock objects layout/spawn-position)
        red (stock objects landscape/red-spawn)]
    (assert (= reached dry) [seed :connected-ground])
    (check-southern! seed model reached)
    (assert (every? reached roads) [seed :road-collisions])
    (assert (= roads (layout/reachable-cells (zipmap (remove roads (landscape/cells)) (repeat :blocked))
                                            layout/spawn-position)) [seed :connected-roads])
    (assert (= roads (visible-road-network roads bridge-cells)) [seed :connected-rendered-roads])
    (assert (every? roads (concat landscape/camps (vals layout/zone-anchors))) [seed :road-destinations])
    (assert (every? (fn [[p k]] (or (not (#{:tree :stone} k)) (some reached (layout/neighbors p)))) objects)
            [seed :resource-access])
    (assert (every? #(= :water (objects %)) (remove bridge-cells wet-cells)) [seed :water-collisions])
    (assert (every? (fn [[[_ y] {:keys [west east]}]]
                      (and (not (wet-cells [west y])) (not (wet-cells [east y]))
                           (every? roads (for [x (range west (inc east))] [x y]))))
                    bridges) [seed :bridges])
    (when mountain/enabled?
      (assert (every? reached mountain/platforms) [seed :mountain-platforms])
      (assert (every? roads mountain/trail) [seed :summit-road])
      (let [regional (:mountain-region model)
            walls (or (:walls regional) (remove wet-cells mountain/blocks))]
        (assert (every? #(= :terrain-blocked (objects %)) walls)
                [seed :mountain-wall-collisions])
        (when regional
          (assert (every? reached (:landings regional)) [seed :regional-stairs]))))
    (when lake/enabled?
      (let [water? #(= :water (objects %))
            local-water (filter #(and (lake/local-cell? %) (water? %)) wet-cells)]
        (assert (seq local-water) [seed :mountain-lake])
        (assert (every? #(lake/water-at? water? % 32 32) local-water) [seed :mountain-lake-centers])))
    (when-let [region (:canyon-region model)]
      (assert (every? reached (concat (:decks region) (:camps canyon/model))) [seed :canyon-v3-access])
      (assert (every? roads (:decks region)) [seed :canyon-v3-road-links])
      (assert (every? #(= :terrain-blocked (objects %)) (:walls region)) [seed :canyon-v3-collisions]))
    (when (and canyon/enabled? (not (:canyon-region model)))
      (assert (every? reached canyon/routes) [seed :canyon-routes (remove reached canyon/routes)])
      (assert (every? roads canyon/routes) [seed :canyon-road-links])
      (assert (every? reached canyon/bridges) [seed :canyon-bridges])
      (assert (every? reached (:camps canyon/model)) [seed :canyon-camps])
      (assert (every? #(= :terrain-blocked (objects %)) (remove wet-cells canyon/blocks))
              [seed :canyon-wall-and-pit-collisions]))
    (if (:settlement model)
      (assert (= (frequencies (vals blue)) (frequencies (vals red))) [seed :balanced-town-resources])
      (assert (= blue red) [seed :symmetric-resources]))
    (assert (= #{:tree :stone} (set (vals blue))) [seed :starting-materials])
    (assert (= 7 (count (set (map landscape/classify (vals climate))))) [seed :biomes])
    (when v5/enabled?
      (assert (some :marsh? (vals bridges)) [seed :marsh-crossing])
      (assert (every? #(<= 0.0 (:vegetation %) 1.0) (vals climate)) [seed :vegetation]))

    (assert (every? (fn [[ox oy]]
                     (some (fn [[x y]]
                             (not-any? #(or (objects %) (roads %) (layout/start-area? %))
                                       [[x y] [(inc x) y] [x (inc y)] [(inc x) (inc y)]]))
                           (for [y (range (- oy 7) (+ oy 7)) x (range (- ox 7) (+ ox 7))] [x y])))
                   [layout/spawn-position landscape/red-spawn]) [seed :building-sites])
    {:ms ms :fingerprint (hash objects) :bridges (count bridges) :roads (count roads)
     :preserved-fingerprint
     (hash [(into {} (filter (fn [[[_ y]]] (< y 50))) objects)
            (into #{} (filter (fn [[_ y]] (< y 50))) roads)
            wet-cells bridges])
     :southern-counts
     (when-let [south (:southern model)]
       {:classified (frequencies (map :kind (vals south)))
        :blocked (frequencies (map :kind (filter :blocked (vals south))))})
     :local-stock (frequencies (vals blue))}))

(let [samples (if v6/enabled? 30 20)
      seeds (take samples (distinct (cons config/world-seed (range))))
      results (mapv verify seeds)
      times (vec (sort (map :ms results)))]
  (assert (= (count results) (count (set (map :fingerprint results)))))
  (assert (= (:fingerprint (first results)) (:fingerprint (verify config/world-seed))))
  (println {:seeds (count seeds) :distinct (count (set (map :fingerprint results)))
            :regional-seeds (vec (filter #(and (= 592321 %) (:canyon-region (layout/generate-world %))) seeds))
            :preserved-fingerprint (hash (mapv :preserved-fingerprint results))
            :generation-median-ms (nth times (quot samples 2)) :generation-p95-ms (nth times (dec (long (Math/ceil (* 0.95 samples)))))
            :generation-max-ms (last times) :default (first results)}))
