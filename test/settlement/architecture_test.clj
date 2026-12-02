(ns settlement.architecture-test
  (:require [clojure.test :refer [deftest is]]
            [settlement.buildings :as buildings]
            [settlement.config :as config]
            [settlement.layout :as layout]
            [settlement.rendering :as render]))

(deftest architecture-keeps-logical-footprints
  (let [p [26 26]]
    (doseq [[kind {:keys [size]}] buildings/catalog
            :let [entry {:type :building :kind kind :team :blue :hp 10 :max-hp 200}
                  old (with-redefs [config/architecture-integrated? false]
                        (render/building-placement p entry false))]]
      (with-redefs [config/architecture-integrated? true]
        (let [layer (render/building-placement p entry false)]
          (is (string? (:architecture-model layer)))
          (is (= (:damage-tier old) (:damage-tier layer)))
          (is (= (* (first size) (second size)) (count (buildings/cells p entry))))
          (is (identical? (:image layer) (:image (render/building-placement p entry false))))
          (let [camera (render/camera {:x 26 :y 26} 800 600)
                scene (render/scene-sprites (assoc layout/initial-objects p entry) camera render/game-scenery)
                built (first (filter #(and (= p (:position %)) (:architecture-model %)) scene))]
            (is (identical? (:image layer) (:image built))))
          (is (not (identical? (:image layer)
                              (:image (render/building-placement p (assoc entry :team :red) false))))))))))

(deftest fence-connections-change-with-neighbours
  (let [p [22 22]
        east [23 22]
        south [22 23]
        fence {:type :building :kind :fence :team :blue}
        layer (fn [objects]
                (render/building-placement p
                  (assoc fence :connections (render/fence-connections objects p)) false))]
    (with-redefs [config/architecture-integrated? true]
      (let [none (layer {p fence})
            line (layer {p fence east fence})
            corner (layer {p fence east fence south fence})]
        (is (not= (:image none) (:image line)))
        (is (not= (:image line) (:image corner)))
        (is (= 2 (render/fence-connections
                   {p fence east {:type :building :kind :watchtower}} p)))
        (is (= (:image none) (:image (layer {p fence}))))))))
