(ns settlement.southern
  (:require [settlement.config :as config]
            [settlement.desert-canyon :as canyon]
            [settlement.landscape :as landscape]
            [settlement.massive-mountain :as mountain]))

(def enabled? (= "7.1" config/world-version))

(def ^:private ridges
  [[[0 67] [9 60] [17 60] [27 65] [39 71]]
   [[0 81] [9 77] [19 77] [32 82] [41 89]]
   [[4 99] [11 89] [12 80] [7 70]]
   [[30 99] [27 90] [28 82] [34 74]]])

(def ^:private gorges
  [[[56 65] [63 70] [70 71] [78 77] [85 78] [99 84]]
   [[58 88] [65 81] [70 81] [78 77] [81 70] [91 66] [99 67]]
   [[67 99] [72 94] [82 91] [87 85] [85 78]]
   [[58 75] [66 77] [70 81] [76 84] [82 91] [97 95]]])

(defn- segments [lines] (mapcat #(partition 2 1 %) lines))
(def ^:private ridge-segments (vec (segments ridges)))
(def ^:private gorge-segments (vec (segments gorges)))

(defn- distance [[x y] [[ax ay] [bx by]]]
  (let [dx (- bx ax) dy (- by ay)
        t (max 0.0 (min 1.0 (/ (+ (* (- x ax) dx) (* (- y ay) dy))
                                 (double (+ (* dx dx) (* dy dy))))))]
    (Math/hypot (- x ax (* t dx)) (- y ay (* t dy)))))

(defn- ramp [n] (max 0.0 (min 1.0 n)))

(defn- legacy-cell? [[x y :as cell]]
  (or (mountain/blocks cell) (mountain/platforms cell) (mountain/route-cells cell)
      (canyon/blocks cell) (canyon/routes cell) (canyon/platforms cell)
      (canyon/props cell) (canyon/oasis-margin? cell)
      (landscape/wet-cells cell) (landscape/bridge-cells cell)
      (<= (abs (- x (landscape/river-center y))) 4)))

(defn field [objects roads]
  (into {}
        (for [[x y :as cell] (landscape/cells) :when (>= y 51)
              :let [west? (< x (landscape/river-center y))
                    edge (ramp (/ (- y 51) 12.0))
                    grain (- (landscape/variation :southern-stone cell) 0.5)
                    nearest (apply min (map #(distance cell %) (if west? ridge-segments gorge-segments)))
                    height (if west?
                             (* edge (+ 12 (* 83 (ramp (- 1 (/ nearest 10.5)))) (* 19 grain)))
                             (* edge (+ 12 (* 75 (ramp (/ (- nearest 1.4) 6.3))) (* 17 grain))))
                    protected? (or (roads cell) (legacy-cell? cell)
                                   (and (objects cell) (not (#{:tree :stone} (objects cell)))))
                    wall? (and (nil? (objects cell))
                               (if west?
                                 (> height (+ 78 (* 8 (Math/sin (* y 0.29)))))
                                 (and (> y 62) (< 2.0 nearest 3.6) (< grain 0.21))))]]
          [cell {:kind (cond protected? :protected
                            (or (< y 54) (< height 8)) :dry
                            west? :mountain :else :canyon)
                 :height (int (max 0 (min 100 height)))
                 :candidate (and (not protected?) wall?)}])))
