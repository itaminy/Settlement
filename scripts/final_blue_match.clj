(require '[settlement.client :as client])

;; The scripted driver authenticates as an ordinary human account and uses
;; the same command dialect as the red bot. It does not import server state.
(let [port (parse-long (or (first *command-line-args*) "5001"))
      connection (client/connect "127.0.0.1" port)
      credentials (try
                    (client/request connection {:type :register :player-id 1
                                                :name "Blue audit" :client-kind :human})
                    (finally (client/close-connection connection)))
      command (str "getenv('RELEASE_INSTANCE',I),getenv('RELEASE_TOKEN',T),"
                   "atom_string(I,IS),atom_string(T,TS),"
                   "run_bot(1,login(credentials(1,IS,TS)),limits(12000,4200),fail,_,R),"
                   "writeln(R),(R=stopped(victory,_)->halt;halt(1))")
      child (ProcessBuilder. ["swipl" "-q" "-s" "prolog/settlement_bot.pl" "-g" command])]
  (assert (= :ok (:status credentials)))
  (doto (.environment child)
    (.put "SETTLEMENT_PORT" (str port))
    (.put "RELEASE_INSTANCE" (:server-instance credentials))
    (.put "RELEASE_TOKEN" (:token credentials)))
  (Thread/sleep 250)
  (let [process (.start (.inheritIO child))]
    (try
      (assert (zero? (.waitFor process)))
      (finally (when (.isAlive process) (.destroy process))))))
(shutdown-agents)
