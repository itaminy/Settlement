(ns settlement.mountain-system
  (:require [clojure.edn :as edn]
            [clojure.java.io :as io]
            [clojure.set :as set]
            [settlement.config :as config]))

(def enabled? (contains? #{"7.1.1" "7.1.2" "7.1.3" "7.1.4"} config/world-version))
(def baked-seed 592321)
(defn regional? [seed] (and enabled? (= baked-seed seed)))

(def library
  (delay (into {} (mapcat #(edn/read-string (slurp (io/resource
                  (str "images/mountain_visual_v3_1/" % ".edn")))))
               ["library" "assembly"])))

(def additions-root "images/mountain_visual_v3_1_additions/")
(def additions
  (delay (edn/read-string (slurp (io/resource (str additions-root "library.edn"))))))

(def polish-sites
  [["sharp-alpine-peak" [5 83]]
   ["layered-granite-cliff" [25 80]]
   ["snow-ridge-extension" [29 93]]
   ["foothill-cluster" [5 59]]])

(def arch-site ["natural-rock-arch" [20 57]])

(def valley-clearings [[6 74] [13 63] [18 87]])

(defn translate [[x y] offsets]
  (into #{} (map (fn [[dx dy]] [(+ x dx) (+ y dy)])) offsets))

(defn site
  "Project Blender's logical footprint independently of the PNG dimensions."
  [id anchor]
  (let [{:keys [cells plateau approaches connections approach-path] :as model} (get @library id)]
    (when-not model
      (throw (ex-info "Unknown V3.1 model" {:id id})))
    {:id id :anchor anchor :model model
     :walls (translate anchor cells)
     :plateau (translate anchor plateau)
     :approaches (translate anchor approaches)
     :approach-path (mapv #(mapv + anchor %) approach-path)
     :connections (mapv #(mapv + anchor %) connections)}))

(defn southwest? [[x y]]
  (and (<= 0 x 49) (<= 50 y (dec config/world-height))))

(def ^:private surface
  (delay (edn/read-string (slurp (io/resource "images/mountain_region_v7_1_1/surface.edn")))))

(defn surface-height [[x y :as cell]]
  (if (southwest? cell) (get-in @surface [(- y 50) x]) 0.0))

(def stairways
  [{:steps [[10 53] [10 54] [10 55] [10 56]]
    :platform #{[9 56] [10 56] [11 56]}}
   {:steps [[36 71] [36 72] [36 73] [36 74]]
    :platform #{[35 74] [36 74] [35 75] [36 75]}}])

(defn surface-lift [cell]
  (long (Math/round (* config/tile-size (Math/cos (Math/toRadians 57)) (surface-height cell)))))

(def chains
  [{:id :north-spurs :height 5.8 :width 8.5
    :axis [[-3 63] [8 59] [16 58] [23 62] [33 64] [43 59]]}
   {:id :west-ridge :height 10.8 :width 10.2
    :axis [[-3 76] [8 75] [14 81] [10 89] [4 97] [6 104]]}
   {:id :south-ridge :height 13.3 :width 11.4
    :axis [[2 103] [14 96] [24 93] [33 96] [43 101]]}
   {:id :east-branch :height 9.8 :width 8.7
    :axis [[26 95] [31 87] [39 83] [43 76] [44 69]]}])

(defn- segment-distance [[x y] [[ax ay] [bx by]]]
  (let [dx (- bx ax)
        dy (- by ay)
        t (min 1.0 (max 0.0 (/ (+ (* (- x ax) dx) (* (- y ay) dy))
                                  (double (+ (* dx dx) (* dy dy))))))]
    (Math/hypot (- x (+ ax (* t dx))) (- y (+ ay (* t dy))))))

(defn- chain-height [cell {:keys [axis width height]}]
  (let [distance (reduce min (map #(segment-distance cell %) (partition 2 1 axis)))
        slope (max 0.0 (- 1.0 (/ distance (* 1.86 width))))]
    (* height slope slope)))

(defn geography
  "Shared regional field. Protected addresses do not acquire elevation or walls."
  [protected]
  (let [clearance (reduce (fn [values [[x y] dx dy]]
                            (let [cell [(+ x dx) (+ y dy)]
                                  t (min 1.0 (/ (Math/hypot dx dy) 3.8))
                                  weight (* t t (- 3 (* 2 t)))]
                              (update values cell #(min (or % 1.0) weight))))
                          {} (for [cell protected, dx (range -3 4), dy (range -3 4)] [cell dx dy]))]
    (into {}
          (for [y (range 50 config/world-height), x (range 50)
                :let [cell [x y]
                      [high shoulder] (sort > (map #(chain-height cell %) chains))
                      taper (min 1.0 (/ (- y 50) 8.0) (/ (- 49 x) 6.0))
                      h (* taper (+ high (* 0.24 shoulder))
                           (+ 0.92 (* 0.09 (Math/sin (+ (* x 0.63) (* y 0.37))))))
                      h (* h (get clearance cell 1.0))]]
            [cell {:height h :protected? (boolean (protected cell))
                   :snow (max 0.0 (min 1.0 (+ (/ (- h 5.2) 5.7) (/ (- y 82) 40.0))))}]))))

(defn accept-sites
  "Accept a composition only when its whole footprint preserves reserved cells
   and the caller's reachability invariant."
  [placements reserved safe?]
  (reduce (fn [{:keys [walls] :as plan} [id anchor]]
            (let [candidate (site id anchor)
                  footprint (:walls candidate)
                  combined (into walls footprint)]
              (if (and (every? southwest? footprint)
                       (not-any? reserved footprint)
                       (empty? (set/intersection walls footprint))
                       (safe? combined))
                (-> plan (assoc :walls combined) (update :sites conj candidate))
                (update plan :rejected conj [id anchor]))))
          {:walls #{} :sites [] :rejected []}
          placements))
