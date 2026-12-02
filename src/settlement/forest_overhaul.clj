(ns settlement.forest-overhaul
  (:require [clojure.java.io :as io]
            [settlement.config :as config]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout])
  (:import [java.awt Color]
           [java.awt.image BufferedImage]
           [javax.imageio ImageIO]))

(defn north? [[_ y]] (< y 49))

(defn- atlas [name count columns size]
  (let [^BufferedImage sheet (ImageIO/read (io/resource (str "images/forest_v7_2_1/" name ".png")))]
    (mapv (fn [i] (.getSubimage sheet (* size (mod i columns))
                               (* size (quot i columns)) size size))
          (range count))))

(def trees (delay (atlas "trees" 27 3 128)))
(def undergrowth (delay (atlas "understory" 36 6 32)))
(def soil (delay (atlas "soil" 18 6 96)))
(def soil-pixels
  (delay (mapv (fn [^BufferedImage im] (.getRGB im 0 0 96 96 nil 0 96)) @soil)))

(defn texture-family [[x y :as p] stand]
  (let [seed (mod config/world-seed 251)
        broad (+ (Math/sin (+ (* x 0.58) (* y 0.23) seed))
                 (Math/cos (- (* y 0.51) (* x 0.29) seed)))]
    (cond
      (layout/clearing? p) [8 9 16]
      (layout/rocky? p) [6 7 15]
      (some landscape/wet-cells (layout/neighbors p)) [3 4 13]
      (= :pine stand) (if (neg? broad) [0 2 12] [2 11 13])
      (neg? broad) [1 5 14]
      :else [5 10 17])))

(defn- seeded [p aspect] (hash [config/world-seed p aspect]))

(defn tree-variant [[x y :as p] stand]
  (let [regional (seeded [(quot (+ x (mod (seeded p :stand) 3)) 5)
                          (quot (+ y (mod (seeded p :stand-y) 3)) 5)] :species)
        local (seeded p :species)
        water? (some landscape/wet-cells (layout/neighbors p))
        species (cond
                  (and water? (= :leaf stand)) 4
                  (= :leaf stand) (mod (if (zero? (mod local 4)) local regional) 4)
                  :else (+ 5 (mod (if (zero? (mod local 4)) local regional) 4)))
        age (mod (seeded p :age) 10)]
    (+ (* species 3) (cond (< age 2) 0 (< age 7) 1 :else 2))))

(def ^:private shadows
  (memoize
   (fn [age]
     (let [image (BufferedImage. 112 36 BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)
           spread (* age 12)]
       (try
         (doseq [[x y w h opacity] [[24 5 (+ 30 spread) 23 12]
                                   [26 7 (+ 25 spread) 19 15]
                                   [29 10 (+ 18 spread) 14 22]
                                   [23 11 16 7 53]]]
           (.setColor g (Color. 28 34 24 opacity))
           (.fillOval g x y w h))
         (finally (.dispose g)))
       image))))

(def ^:private scaled-tree
  (memoize
   (fn [variant size]
     (let [^BufferedImage source (get @trees variant)
           opaque (for [y (range 128) x (range 128)
                        :when (not= 0 (unsigned-bit-shift-right (.getRGB source x y) 24))]
                    [x y])
           xs (map first opaque) ys (map second opaque)
           left (max 0 (dec (apply min xs))) top (max 0 (dec (apply min ys)))
           right (min 128 (+ 2 (apply max xs))) bottom (min 128 (+ 2 (apply max ys)))
           ox (quot (* left size) 128) oy (quot (* top size) 128)
           w (- (quot (* right size) 128) ox) h (- (quot (* bottom size) 128) oy)
           image (BufferedImage. w h BufferedImage/TYPE_INT_ARGB_PRE)
           g (.createGraphics image)]
       (try
         (.setRenderingHint g java.awt.RenderingHints/KEY_INTERPOLATION
                            java.awt.RenderingHints/VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
         (.drawImage g source (- ox) (- oy) size size nil)
         (finally (.dispose g)))
       {:image image :width w :height h :offset-x ox :offset-y oy}))))

(defn- tree-layer [variant size cx foot]
  (let [{:keys [offset-x offset-y] :as sprite} (scaled-tree variant size)]
    (assoc (dissoc sprite :offset-x :offset-y)
           :x (+ (- cx (quot size 2)) offset-x)
           :y (+ (- foot (quot (* size 120) 128)) offset-y)
           :foot-y foot :forest-tree? true :natural? true :ground-shadow? true
           :forest-shadow {:image (shadows (mod variant 3)) :x (- cx 30) :y (- foot 12)})))

(defn decorate-tree [stand {[x y :as p] :position px :x width :width foot-y :foot-y :as layer}]
  (let [variant (tree-variant p stand)
        size (nth [123 151 166] (mod variant 3))
        fy (+ foot-y (- (mod (seeded p :tree-feet) 19) 9))
        hx (quot (+ x (mod (seeded p :edge) 3)) 4)
        dy (- (mod (seeded [hx (quot y 4)] :grove) 13) 6)
        cx (+ px (quot width 2) dy (- (mod (seeded p :tree-centre) 19) 9))]
    (assoc (merge layer (tree-layer variant size cx fy)) :forest-variant variant)))

(defn- sapling-layer [[x y :as p] stand]
  (let [neighbors (layout/neighbors p)
        occupied (keep layout/initial-objects neighbors)
        patch (mod (seeded [(quot (+ x 1) 3) (quot (+ y 1) 3)] :sapling-grove) 11)]
    (when (and (some #{:tree} occupied)
               (<= (count occupied) 2)
               (not-any? layout/road-cells neighbors)
               (not (layout/clearing? p))
               (< (mod (seeded p :sapling) 17) (+ patch 3)))
      (let [id (* 3 (quot (tree-variant p stand) 3))
            size (nth [97 119 136] (mod (seeded p :sapling-size) 3))
            cx (+ (* x 64) 20 (mod (seeded p :sapling-x) 24))
            foot (+ (* y 64) 36 (mod (seeded p :sapling-y) 16))]
        (assoc (tree-layer id size cx foot)
               :kind :tree-small :position p :woodland-sapling? true)))))

(defn- place-undergrowth [[x y :as p] stand]
  (when (and (north? p) stand (not (layout/road-cells p)) (not (layout/start-area? p))
             (not (layout/house-clearance? p)))
    (let [grove (mod (seeded [(quot x 3) (quot y 3)] :understory-density) 12)
          clearing? (layout/clearing? p)
          choices (cond
                    clearing? [3 5 11 13 15]
                    (= :pine stand) [1 2 4 5 6 7 8 9 10 12 13 14 16 17]
                    :else [0 1 2 3 4 5 6 7 8 9 10 11 13 14 15 17])]
      (or (sapling-layer p stand)
          (when (< (mod (seeded p :understory) 23) (if clearing? 2 (+ 3 grove)))
            (let [id (+ (* 2 (nth choices (mod (seeded p :prop) (count choices))))
                        (mod (seeded p :prop-shape) 2))
                  sx (+ (* x 64) 10 (mod (seeded p :prop-x) 14))
                  sy (+ (* y 64) 11 (mod (seeded p :prop-y) 16))]
              {:kind :woodland-understory :position p :understory-variant id
               :image (get @undergrowth id) :x sx :y sy :width 32 :height 32
               :foot-y (+ sy 26)}))))))

(def undergrowth-layer (memoize place-undergrowth))
