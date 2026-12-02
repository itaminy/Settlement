(ns settlement.canyon-system
  (:require [settlement.config :as config]
            [settlement.desert-canyon :as prior]
            [settlement.landscape :as landscape]))

(defn active? [seed]
  (and (contains? #{"7.1.2" "7.1.3" "7.1.4"} config/world-version) (= seed 592321)))

(def origin [54 57])
(def size [46 43])

(defn region? [cell]
  (= :desert (landscape/biome cell)))

(def stairway {:steps [[96 87] [96 88] [96 89] [96 90] [96 91]]
               :platform #{[96 91] [97 91] [96 92] [97 92]}})
(def bridges
  [{:at [66 66] :kind :short :radius 3}
   {:at [67 80] :kind :suspended :radius 4}
   {:at [66 93] :kind :natural :radius 3}
   {:at [80 64] :kind :reinforced :radius 3}
   {:at [81 76] :kind :stone :radius 3}
   {:at [83 90] :kind :stone :radius 3}])

(def decks
  (into #{} (for [{[x y] :at :keys [radius] :or {radius 1}} bridges
                  dx (range (- radius) (inc radius))]
              [(+ x dx) y])))

(def bridge-approaches
  (into #{} (for [{[x y] :at :keys [radius] :or {radius 1}} bridges, side [-1 1]]
              [(+ x (* side (inc radius))) y])))

(def lifts
  (merge (zipmap (:platform stairway) (repeat 24))
         (zipmap (:steps stairway) [0 6 12 18 24])
         (zipmap decks (repeat 6))))
(def portal [[85 82] [85 83] [85 84]])
(def arch-supports #{[84 83] [86 83]})

(def corridors
  [{:width 1.35 :line [[73 66] [79 66] [83 68] [88 68] [93 70] [96 73]
                       [96 78] [95 81] [96 85] [92 90] [87 94] [83 93] [79 90] [73 89]]}
   {:width 1.25 :line [[74 66] [76 71] [78 74] [78 79] [76 83] [74 87]]}
   {:width 1.35 :line [[83 68] [84 72] [87 74] [91 74] [94 76] [96 78]]}
   {:width 1.55 :line [[78 79] [82 82] [84 85] [88 88] [93 90]]}
   {:width 0.95 :line [[88 93] [90 96] [89 98]]}
   {:width 1.15 :line [[82 82] [84 78] [86 76] [87 74]]}
   {:width 2.1 :line [[66 61] [67 68] [64 74] [65 80] [61 86] [65 91] [68 99]]}
   {:width 1.55 :line [[67 68] [73 66] [81 62] [89 62] [96 65]]}
   {:width 1.75 :line [[64 75] [71 75] [75 78] [78 79]]}
   {:width 1.65 :line [[65 91] [71 93] [78 95] [84 96] [90 96]]}])

(def ^:private protected
  (into (set (:camps prior/model)) prior/bridges))

(defn- segment-distance [[x y] [[ax ay] [bx by]]]
  (let [dx (- bx ax) dy (- by ay)
        t (max 0.0 (min 1.0 (/ (+ (* (- x ax) dx) (* (- y ay) dy))
                                (double (+ (* dx dx) (* dy dy))))))
        u (- x ax (* t dx)) v (- y ay (* t dy))]
    (Math/sqrt (+ (* u u) (* v v)))))

(def main-ravines
  [{:line [[65 62] [66 66] [67 71] [67 76] [67 80] [68 84] [68 89] [67 94] [66 96]]
    :radius 2.55 :depth 3.2}
   {:line [[79 61] [80 64] [79 69] [80 73] [81 76] [81 81] [82 85] [83 90] [83 92]]
    :radius 2.35 :depth 2.7}])

(def ravine-branches
  [{:line [[67 71] [70 71] [73 72] [76 71] [79 69]] :radius 1.30 :depth 2.5}
   {:line [[68 84] [71 84] [74 83] [77 83] [81 81]] :radius 1.38 :depth 2.5}
   {:line [[67 94] [64 93] [61 92] [58 90] [56 89]] :radius 1.15 :depth 2.35}
   {:line [[80 64] [84 63] [88 64] [92 65]] :radius 1.16 :depth 2.25}])

(defn ravine-depth [[x y :as cell]]
  (if (or (not (region? cell)) (landscape/wet-cells cell) (prior/oasis-margin? cell)
          (prior/near-bridge? cell) (protected cell) (bridge-approaches cell)
          (arch-supports cell) (some #{cell} portal)
          (and (lifts cell) (not (decks cell))))
    0.0
    (reduce max
            (for [{:keys [line radius depth]} (concat main-ravines ravine-branches)
                  :let [d (reduce min (map #(segment-distance cell %) (partition 2 1 line)))
                        variation (* 0.5 (Math/sin (+ (* x 0.58) (* y 0.48))))
                        edge (- (+ radius variation) d)]]
              (if (pos? edge)
                (* (min 1.0 (+ 0.42 (* 0.45 edge)))
                   (+ depth (* 0.24 (Math/cos (- (* x 0.31) (* y 0.41))))))
                0.0)))))

(defn- corridor-distance [cell]
  (reduce min (for [{:keys [width line]} corridors
                    segment (partition 2 1 line)]
                (- (segment-distance cell segment) width))))

(defn- rounded-distance [[x y] [cx cy rx ry]]
  (* (min rx ry) (- (Math/hypot (/ (- x cx) (double rx)) (/ (- y cy) (double ry))) 1.0)))

(defn height-at [[x y :as cell]]
  (let [mask (reduce min
                     (corridor-distance cell)
                     (concat (map #(segment-distance cell [% (update % 0 inc)]) protected)
                             (map #(rounded-distance cell %) [[90 79 5.9 4.7]
                                                              [75 89 6.0 5.0]])))
        grain (+ (* 0.35 (Math/sin (+ (* x 1.59) (* y 0.84))))
                 (* 0.25 (Math/cos (- (* x 0.74) (* y 1.13)))))
        base (max 0.0 (min 1.0 (/ (+ mask grain 0.29) 2.1)))
        relief (+ 2.1 (* 0.95 (Math/cos (+ (* x 0.32) (* y 0.17))))
                  (* 0.52 (Math/sin (- (* y 0.53) (* x 0.46)))))
        floor (if (and (> mask -1.08) (not (prior/oasis-margin? cell))) 0.14 0.0)]
    (if (landscape/wet-cells cell)
      0.0
      (+ floor (* relief base base (- 3.0 (* 2.0 base)))))))

(defn candidate-wall? [cell]
  (and (region? cell) (not (protected cell)) (not (prior/oasis-margin? cell))
       (> (height-at cell) 0.70)))
