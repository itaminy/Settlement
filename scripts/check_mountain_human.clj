(require '[settlement.client :as client]
         '[settlement.layout :as layout]
         '[settlement.server :as server])
(import '[java.net InetAddress ServerSocket])

(def directions [[:up [0 -1]] [:down [0 1]] [:left [-1 0]] [:right [1 0]]])

(defn route [start goal occupied]
  (loop [queue (conj clojure.lang.PersistentQueue/EMPTY [start []]) seen #{start}]
    (when-let [[cell path] (peek queue)]
      (if (= cell goal)
        path
        (let [next (for [[direction delta] directions
                         :let [target (mapv + cell delta)]
                         :when (and (some #{target} (layout/neighbors cell))
                                    (not (occupied target)) (not (seen target)))]
                     [target (conj path direction)])]
          (recur (into (pop queue) next) (into seen (map first next))))))))

(assert (= ["natural-rock-arch" [20 57]] (:arch layout/mountain-region)))
(with-open [listener (ServerSocket. 0 16 (InetAddress/getLoopbackAddress))]
  (let [worker (future (server/serve! listener))
        socket (client/connect "127.0.0.1" (.getLocalPort listener))
        request #(client/request socket %)
        snapshot #(get (request {:type :state}) :world)
        actor #(get-in (snapshot) [:players 9004])
        walk! (fn [direction]
                (let [response (request {:type :move :player-id 9004 :direction direction})]
                  (assert (= :ok (:status response)) (select-keys response [:status :code]))))]
    (try
      (assert (= :ok (:status (request {:type :register :client-kind :human :player-id 9004 :name "Blue check"}))))
      (assert (= :blue (:team (actor))))
      (let [path (route ((juxt :x :y) (actor)) [20 58] (:objects (snapshot)))]
        (assert (seq path))
        (run! walk! path)
        (doseq [y [57 56]]
          (walk! :up)
          (assert (= [20 y] ((juxt :x :y) (actor)))))
        (let [stairs (route [20 56] [10 53] (:objects (snapshot)))]
          (assert (seq stairs))
          (run! walk! stairs)
          (doseq [y [54 55 56 55 54 53]]
            (walk! (if (< (:y (actor)) y) :down :up))
            (assert (= [10 y] ((juxt :x :y) (actor))))))
        (println {:team :blue :approach-steps (count path) :portal-steps 2 :stair-steps 6}))
      (finally
        (client/close-connection socket)
        (.close listener)
        (deref worker 3000 nil)))))
(shutdown-agents)
