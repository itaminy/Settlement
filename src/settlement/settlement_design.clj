(ns settlement.settlement-design
  (:require [settlement.config :as config]
            [settlement.landscape :as landscape]))

(def bounds [69 1 96 22])
(def main-gate [76 22])
(def square [82 11])
(def exits #{[69 10] [69 11] [96 7] [96 8] [75 22] [76 22] [77 22]})

(defn town-cell? [[x y]]
  (let [[left top right bottom] bounds]
    (and (<= left x right) (<= top y bottom))))

(def ^:private buildings
  [["great-hall" 80 6 4 3 1.24]
   ["covered-market" 87 8 3 2 1.12]
   ["market-tent" 86 12 2 2 0.94]
   ["tavern" 79 13 3 2 1.02]
   ["roofed-well" 83 11 1 1 0.88]
   ["stone-storey" 72 4 3 2 1.10]
   ["large-timber-house" 72 8 3 2 1.10]
   ["timber-storey" 73 13 2 2 1.08]
   ["porch-house" 72 17 2 2 0.99]
   ["thatch-house" 77 15 2 2 1.04]
   ["log-house" 82 19 2 2 1.02]
   ["stone-house" 85 17 2 2 1.04]
   ["large-sawmill" 90 4 4 2 1.14]
   ["timber-storehouse" 91 8 3 2 1.03]
   ["carpentry" 91 12 3 2 1.05]
   ["smithy" 90 16 3 2 1.07]
   ["stone-storehouse" 91 19 3 2 1.05]
   ["fortified-tower" 70 19 2 2 1.17]
   ["stone-watchtower" 94 18 2 2 1.12]
   ["high-watchtower" 94 2 2 2 1.09]])

(def ^:private props
  [["stall" 85 10] ["produce-basket" 86 10] ["market-cart" 86 15]
   ["bench" 71 8] ["bench" 71 15] ["barrel-stack" 78 13]
   ["lamp" 77 10] ["lamp" 79 10] ["lamp" 84 9] ["lamp" 84 13]
   ["lamp" 78 21] ["lamp" 88 20] ["woodpile" 89 6]
   ["split-wood" 94 5] ["wagon" 90 10] ["handcart" 94 16]
   ["crate-stack" 94 9] ["crate" 90 19] ["workbench" 94 13]
   ["anvil" 93 17] ["barrel" 89 19] ["sign" 74 21]])

(defn- rect [x y w h]
  (for [cy (range y (+ y h)) cx (range x (+ x w))] [cx cy]))

(defn- distance [[x y] [a b]] (+ (abs (- x a)) (abs (- y b))))

(defn- building [{:keys [model cell] :as p} [w h]]
  (let [[x y] cell]
    (assoc p :cells (vec (rect x y w h)) :size [w h]
           :door [(+ x (quot w 2)) (+ y h)]
           :district :town :model model)))

(defn- fortifications []
  (let [[left top right bottom] bounds
        supports #{[75 22] [77 22]}]
    (concat
     [{:model "stone-gate" :cell main-gate :cells (vec (sort supports)) :size [3 1]
       :gate? true :door [76 23] :district :town}]
     (for [[x y :as p] (rect left top (inc (- right left)) (inc (- bottom top)))
           :let [horizontal? (#{top bottom} y)
                 vertical? (#{left right} x)]
           :when (and (or horizontal? vertical?) (not (exits p)))]
       {:model (if (and horizontal? vertical?) "stone-wall--corner" "stone-wall--straight")
        :cell p :cells [p] :size [1 1] :wall (cond
                                           (and horizontal? vertical?) :corner
                                           horizontal? :horizontal
                                           :else :vertical)
        :district :town}))))

(defn- road-surfaces [occupied]
  (let [paving (set (concat (rect 80 9 5 5) (rect 79 10 7 3)))
        arteries (concat (rect 69 10 25 2) (rect 94 7 3 2) (rect 94 9 2 3) (rect 76 8 2 14)
                         (rect 78 14 12 2) (rect 88 6 2 14)
                         (rect 74 20 17 1))
        alleys (concat (rect 75 4 1 14) (rect 84 4 1 13)
                       (rect 71 6 9 1) (rect 73 15 14 1)
                       (rect 92 6 1 15))]
    (into {} (comp (remove occupied)
                   (map (fn [p] [p (cond (paving p) :stone
                                          (some #{p} arteries) :avenue
                                          :else :dirt)])))
          (concat alleys arteries paving [main-gate [76 23]]))))

(defn- approach [start surfaces solid? neighbors]
  (loop [queue (conj clojure.lang.PersistentQueue/EMPTY start) parents {start nil}]
    (when-let [cell (peek queue)]
      (if (surfaces cell)
        (rest (take-while some? (iterate parents cell)))
        (let [nexts (remove #(or (parents %) (= start %) (solid? %) (not (town-cell? %)))
                            (neighbors cell))]
          (recur (into (pop queue) nexts) (into parents (map #(vector % cell) nexts))))))))

(defn- move-resources [objects cleared solids roads protected open-from neighbors]
  (let [resources (sort-by (juxt #(distance [76 25] (first %)) first)
                           (filter (comp #{:tree :stone} val) (select-keys objects cleared)))
        outside (for [y (range 0 42) x (range 63 100)
                      :let [p [x y]]
                      :when (and (not (town-cell? p)) (not (and (= y 0) (<= 68 x 97)))
                                 (not (roads p)) (not (protected p))
                                 (not (landscape/wet-cells p)))]
                  p)
        origin [23 25]
        red-start landscape/red-spawn
        starter? #(<= (distance red-start %) 7)]
    (reduce
     (fn [{:keys [objects moved] :as result} [from kind]]
       (let [target (some (fn [p]
                            (when (and (not (objects p)) (= (starter? from) (starter? p)))
                              (let [proposed (assoc objects p kind)
                                    open (open-from proposed origin)]
                                (when (and (= 10000 (+ (count open) (count proposed)))
                                           (some open (neighbors p))
                                           (every? (fn [[q k]] (or (not (#{:tree :stone} k))
                                                                   (some open (neighbors q)))) proposed))
                                  p))))
                          (sort-by (juxt #(distance from %) identity) outside))]
         (when-not target (throw (ex-info "No accessible relocation" {:resource from :type kind})))
         (assoc result :objects (assoc objects target kind)
                       :moved (assoc moved from target))))
     {:objects (into (apply dissoc objects cleared) (zipmap solids (repeat :terrain-blocked)))
      :moved {}} resources)))

(defn plan [objects roads protected open-from neighbors seed]
  (when (and config/settlement-design? (= 592321 seed))
    (let [[left top right bottom] bounds
          footprint (into (set (rect left top (inc (- right left)) (inc (- bottom top))))
                          (for [x (range (dec left) (+ right 2))] [x 0]))
          clearable #{:tree :stone}
          cleared (filter #(clearable (objects %)) footprint)
          permanent (apply dissoc objects cleared)
          authored (concat (for [[model x y w h scale] buildings]
                             (building {:model model :cell [x y] :scale scale} [w h]))
                           (fortifications))
          cells (mapcat :cells authored)
          solids (set cells)
          structures (into permanent (zipmap solids (repeat :terrain-blocked)))
          surfaces (reduce (fn [surfaces {:keys [door]}]
                             (if door
                               (into surfaces (map #(vector % :dirt)
                                                   (approach door surfaces structures neighbors)))
                               surfaces))
                           (road-surfaces structures) authored)
          existing-courtyard
          [{:model "shelter" :cell [80 20] :district :town :size [2 1] :scale 1.05}
           {:model "workbench" :cell [82 17] :district :town :size [1 1] :scale 0.96}
           {:model "barrel-stack" :cell [80 17] :district :town :size [1 1] :scale 0.90}]
          decor (for [[model x y] props :let [p [x y]] :when (not (structures p))]
                  {:model model :cell p :decorative? true :district :town :size [1 1] :scale 0.85})]
      (when-not (and (= (count cells) (count solids))
                     (not-any? #(or (permanent %) (roads %) (protected %)) solids)
                     (every? #(or (nil? (:door %)) (not (structures (:door %)))) authored))
        (throw (ex-info "Town footprint conflicts with authored terrain"
                        {:conflicts (vec (filter #(or (permanent %) (roads %) (protected %)) solids))
                         :duplicate-cells (- (count cells) (count solids))
                         :doors (vec (keep #(when (structures (:door %)) (:door %)) authored))})))
      (let [open (open-from structures [23 25])
            isolated (vec (for [y (range 100) x (range 100) :let [p [x y]]
                                :when (not (or (structures p) (open p)))] p))]
        (when (seq isolated)
          (throw (ex-info "Town isolates free cells" {:cells isolated}))))
      (let [gate-approaches (set (mapcat #(cons % (neighbors %)) exits))
            {:keys [objects moved]} (move-resources objects cleared solids roads
                                                    (into protected gate-approaches) open-from neighbors)]
        {:objects objects :placements (into {} (map (juxt :cell identity))
                                            (concat authored decor existing-courtyard))
         :surfaces surfaces :districts {:town {:center square :bounds bounds}}
         :moved moved :clearing footprint}))))
