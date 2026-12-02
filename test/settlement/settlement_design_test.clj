(ns settlement.settlement-design-test
  (:require [clojure.test :refer [deftest is]]
            [settlement.config :as config]
            [settlement.buildings :as buildings]
            [settlement.landscape :as landscape]
            [settlement.layout :as layout]
            [settlement.settlement-design :as design]
            [settlement.world :as world]))

(deftest neutral-plans-keep-network-and-resources
  (let [base (if config/settlement-design?
               (with-redefs [config/settlement-design? false] (layout/generate-world 592321))
               {:objects layout/initial-objects :roads layout/road-cells})
        previous (:objects base)
        roads (:roads base)]
    (with-redefs [config/settlement-design? true]
      (let [plan #(design/plan previous roads buildings/protected-cells
                               layout/reachable-cells layout/neighbors %)
            {:keys [objects placements surfaces moved clearing]} (plan 592321)
            open (layout/reachable-cells objects layout/spawn-position)
            resources #(into {} (filter (comp #{:tree :stone} val)) %)
            stock (fn [objects [x y]]
                    (frequencies (for [[[a b] kind] (resources objects)
                                       :when (<= (+ (abs (- x a)) (abs (- y b))) 7)] kind)))]
        (is (= 806 (count (resources objects))))
        (is (= (frequencies (vals (resources previous))) (frequencies (vals (resources objects)))))
        (is (= (into {} (map (fn [[from kind]] [(get moved from from) kind]))
                     (resources previous))
               (resources objects)))
        (is (not-any? (resources objects) clearing))
        (is (= (stock objects layout/spawn-position) (stock objects landscape/red-spawn)))
        (is (every? design/town-cell? (keys placements)))
        (is (= 10000 (+ (count open) (count objects))))
        (is (every? open roads))
        (is (buildings/access-safe? {:players {}} objects))
        (is (every? open (keys surfaces)))
        (is (nil? (plan 592322)))
        (is (= placements (:placements (plan 592321))))
        (is (= 1 (count (filter :gate? (vals placements)))))
        (doseq [{:keys [cell cells door gate?]} (vals placements)]
          (is (every? #(= :terrain-blocked (objects %)) cells))
          (when door (is (open door)))
          (when gate?
            (is (open cell))
            (is (open (update cell 1 dec)))))
        (doseq [start [layout/spawn-position landscape/red-spawn]
                dx (range -3 4) dy (range -3 4)
                :when (<= (+ (abs dx) (abs dy)) 3)
                :let [p (mapv + start [dx dy])]]
          (is (= (previous p) (objects p))))
        (is (= {:blue 0 :red 0} (get-in (world/get-world) [:match :scores])))))))
